package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

import org.apache.xerces.impl.xpath.regex.RegularExpression;
import org.junit.jupiter.api.Test;

/**
 * Compares the translated patterns with the regular expressions of Xerces in XML Schema mode: both must accept the
 * same strings. The translated patterns are run with {@link Pattern}, which reads them like ECMAScript with the
 * {@code u} flag.
 */
public class XsdRegexTest {

    // strings for random values: letters, digits, name characters, spaces and characters with a meaning in a regex
    private static final int[] ALPHABET = "aAbzZ09:-_. \t\n^$[]\\|\u00E9\u03A9\u0300\u0660\u00A0\u2028"
        .codePoints().toArray();

    // the general categories, for STABLE
    private static final List<String> CATEGORIES = List.of("L", "Lu", "Ll", "Lt", "Lm", "Lo", "M", "Mn", "Mc", "Me",
        "N", "Nd", "Nl", "No", "P", "Pc", "Pd", "Ps", "Pe", "Pi", "Pf", "Po", "Z", "Zs", "Zl", "Zp", "S", "Sm", "Sc",
        "Sk", "So", "C", "Cc", "Cf", "Co", "Cn", "Cs");

    // the characters which are in the same categories for Xerces and Java: Xerces has an old Unicode version
    private static final BitSet STABLE = stableCharacters();

    private static final List<String> TRANSLATABLE = List.of(
        // characters, groups, quantifiers
        "abc", "a|b", "a(b|c)d", "a{2,3}", "a{2,}", "a{2}", "a?b*c+", "(ab)*", "",
        // characters which are ordinary in XML Schema, escapes
        "a^b$", "\\^\\$", "\\.\\-\\[\\]\\{\\}\\(\\)\\|\\\\\\?\\*\\+", "\\n\\t\\r", "a-b", "/",
        // multi-character escapes
        ".", "\\s", "\\S", "\\d", "\\D", "\\w", "\\W", "\\i", "\\I", "\\c", "\\C",
        // classes
        "[a-z]", "[^a-z]", "[-a]", "[a-]", "[a\\-z]", "[\\^a]", "[a^]", "[\\[\\]]", "[\\n\\t]", "[.]",
        "[\\sa]", "[\\Sa]", "[^\\Sa]", "[\\S\\D]", "[^\\S\\W]", "[\\w]", "[\\wé]", "[^\\w]", "[\\i\\d]",
        "[\\w\\d]+", "[\\S\\w]+", "[\\d\\S\\W]", "[^\\d\\S\\W]",
        // & is an intersection in a class of Java
        "[a&&b]", "[&&]", "[&]", "a&&b", "[^&]",
        // subtractions
        "[a-z-[aeiou]]", "[^a-z-[x]]", "[\\w-[\\d]]", "[a-z-[b-y-[m]]]", "[\\c-[:]]", "[\\i-[:]][\\c-[:]]*",
        // categories and blocks
        "\\p{Lu}", "\\P{Lu}", "\\p{L}", "\\p{Nd}", "\\p{M}", "[\\p{Lu}\\d]", "[^\\p{Lu}]", "[\\P{L}a]",
        "\\p{IsBasicLatin}", "\\P{IsBasicLatin}", "[\\p{IsGreek}a]", "[^\\P{IsBasicLatin}]",
        "\\p{IsLatin-1Supplement}+", "\\p{IsPrivateUse}", "[\\P{IsPrivateUse}a]", "\\p{IsSpecials}",
        // patterns of real schemas
        "mcr-[a-zA-Z]{1,8}:[\\c-[:]]+", "[a-zA-Z]{1,3}:[\\c-[:]]+", "([a-zA-Z]{1,8})(-[a-zA-Z0-9]{1,8})*",
        "\\d{4}-\\d{4}-\\d{4}-\\d{3}[\\dX]", "\\d{4}(-\\d{2}(-\\d{2})?)?", "[\\-+]?[0-9]+", "\\c+", "\\i\\c*");

    private static final List<String> UNTRANSLATABLE = List.of(
        "[a", "a)", "(a", "a{3,2}", "a{,2}", "{2}", "*a", "a**", "\\x", "\\p{Xx}", "\\p{IsUnknownBlock}",
        // a block of later versions of XML Schema
        "\\p{IsEmoticons}", "[]",
        "[^]", "[z-a]", "[a-\\d]", "[[a]]", "a]", "a}");

    @Test
    public void sameAsXerces() {
        List<String> failures = new ArrayList<>();
        for (String xsdRegex : TRANSLATABLE) {
            RegularExpression xerces = new RegularExpression(xsdRegex, "X");
            String translated = XsdRegex.toEcmaScript(xsdRegex).orElse(null);
            if (translated == null) {
                failures.add("'" + xsdRegex + "' not translated");
                continue;
            }
            Pattern pattern = Pattern.compile(translated);
            for (String value : values(xsdRegex)) {
                boolean expected = xerces.matches(value);
                if (expected != pattern.matcher(value).matches()) {
                    failures.add("'" + xsdRegex + "' -> '" + translated + "' with '" + escape(value) + "': Xerces "
                        + expected);
                    break;
                }
            }
        }
        assertTrue(failures.isEmpty(), () -> String.join("\n", failures));
    }

    /**
     * Alternatives which match the same characters backtrack exponentially when a long value doesn't match.
     */
    @Test
    public void noExponentialBacktracking() {
        String value = "1".repeat(40) + "!";
        for (String xsdRegex : List.of("[\\w\\d]+", "[\\d\\S\\w]+", "([\\i\\c]|\\C)+")) {
            Pattern pattern = Pattern.compile(XsdRegex.toEcmaScript(xsdRegex).orElseThrow());
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> pattern.matcher(value).matches(), xsdRegex);
        }
    }

    /**
     * Every block Xerces knows, at the bounds of its ranges.
     */
    @Test
    public void blocks() throws Exception {
        Field field = Class.forName("org.apache.xerces.impl.xpath.regex.Token").getDeclaredField("blockNames");
        field.setAccessible(true);
        String[] blockNames = (String[]) field.get(null);
        assertEquals(93, blockNames.length);
        for (String blockName : blockNames) {
            String xsdRegex = "\\p{Is" + blockName.replace(" ", "") + "}";
            RegularExpression xerces = new RegularExpression(xsdRegex, "X");
            String translated = XsdRegex.toEcmaScript(xsdRegex).orElse(null);
            assertNotNull(translated, xsdRegex);
            Pattern pattern = Pattern.compile(translated);
            // the bounds of the ranges, where Xerces changes its mind: every character of the BMP, beyond in steps
            // which are searched for the bound when Xerces changes its mind
            int previous = 0;
            for (int c = 1; c <= Character.MAX_CODE_POINT; c += c < 0x10000 ? 1 : 16) {
                if (Character.isSurrogate((char) c) && c < 0x10000) {
                    continue;
                }
                if (xerces.matches(Character.toString(c)) != xerces.matches(Character.toString(previous))) {
                    for (int bound = previous + 1; bound <= c; bound++) {
                        if (!Character.isSurrogate((char) bound) || bound >= 0x10000) {
                            String value = Character.toString(bound);
                            assertEquals(xerces.matches(value), pattern.matcher(value).matches(),
                                xsdRegex + " at U+" + Integer.toHexString(bound));
                        }
                    }
                }
                previous = c;
            }
        }
    }

    @Test
    public void surroundingWhitespace() {
        String translated = XsdRegex.toEcmaScript(List.of("[a-z]{2}", "d."), true).orElseThrow();
        Pattern pattern = Pattern.compile(translated);
        assertTrue(pattern.matcher("de").matches());
        assertTrue(pattern.matcher(" de\t\n").matches());
        assertFalse(pattern.matcher("d e").matches());
        assertFalse(pattern.matcher(" en").matches());
        assertFalse(Pattern.compile(XsdRegex.toEcmaScript(List.of("[a-z]{2}"), false).orElseThrow())
            .matcher(" de").matches());
    }

    /**
     * Alternatives of a larger regular expression, each with its own whitespace, like the members of a union.
     */
    @Test
    public void alternatives() {
        String language = XsdRegex.toEcmaScriptAlternative(List.of("[a-z]{2}", "d."), true).orElseThrow();
        String code = XsdRegex.quote("a.b*(c)|");
        assertEquals("a\\.b\\*\\(c\\)\\|", code);
        Pattern pattern = Pattern.compile("^(?:" + language + "|" + code + "|" + XsdRegex.quote("") + ")$");
        assertTrue(pattern.matcher(" de ").matches());
        assertTrue(pattern.matcher("a.b*(c)|").matches());
        assertTrue(pattern.matcher("").matches());
        // the lookahead of the first alternative looks up to the end of the value
        assertFalse(pattern.matcher("en").matches());
        assertFalse(pattern.matcher(" a.b*(c)|").matches());
        assertFalse(pattern.matcher(" ").matches());
        assertFalse(pattern.matcher("axb*(c)|").matches());
        assertEquals("\\u0020\\u000A", XsdRegex.quote(" \n"));
        Pattern literals = Pattern.compile("^" + XsdRegex.withSurroundingWhitespace("INF|NaN") + "$");
        assertTrue(literals.matcher(" INF\n").matches());
        assertFalse(literals.matcher("INFNaN").matches());
    }

    @Test
    public void untranslatable() {
        for (String xsdRegex : UNTRANSLATABLE) {
            assertTrue(XsdRegex.toEcmaScript(xsdRegex).isEmpty(), xsdRegex);
        }
    }

    @Test
    public void anchored() {
        assertEquals("^(?:a\\^b\\$)$", XsdRegex.toEcmaScript("a^b$").orElseThrow());
        assertEquals("^(?:[^\\n\\r\\u2028\\u2029]-[0-9])$", XsdRegex.toEcmaScript(".-[0-9]").orElseThrow());
        assertEquals("^(?:(?:(?![aeiou])[a-z]))$", XsdRegex.toEcmaScript("[a-z-[aeiou]]").orElseThrow());
    }

    @Test
    public void allPatterns() {
        // a value must match each pattern: all but the last are lookaheads
        String translated = XsdRegex.toEcmaScript(List.of("\\d{13}|\\d{4}-\\d{3}[\\dX]", ".*-.*")).orElseThrow();
        assertEquals("^(?=(?:\\p{Nd}{13}|\\p{Nd}{4}-\\p{Nd}{3}[\\p{Nd}X])$)"
            + "(?:[^\\n\\r\\u2028\\u2029]*-[^\\n\\r\\u2028\\u2029]*)$", translated);
        Pattern pattern = Pattern.compile(translated);
        assertTrue(pattern.matcher("1234-567X").matches());
        assertFalse(pattern.matcher("1234567890123").matches());
        // an untranslatable pattern is left out
        assertEquals("^(?:a)$", XsdRegex.toEcmaScript(List.of("[", "a")).orElseThrow());
        assertTrue(XsdRegex.toEcmaScript(List.of("[")).isEmpty());
    }

    /**
     * Every character of the BMP except surrogates, some characters beyond, strings of the characters of the pattern
     * and random strings.
     */
    private static List<String> values(String xsdRegex) {
        List<String> values = new ArrayList<>();
        STABLE.stream().forEach(c -> values.add(Character.toString(c)));
        values.add("");
        Random random = new Random(xsdRegex.hashCode());
        int[] patternChars = xsdRegex.codePoints().toArray();
        for (int i = 0; i < 2000; i++) {
            StringBuilder value = new StringBuilder();
            int length = random.nextInt(14);
            for (int j = 0; j < length; j++) {
                boolean fromPattern = patternChars.length > 0 && random.nextBoolean();
                int c = fromPattern ? patternChars[random.nextInt(patternChars.length)]
                    : ALPHABET[random.nextInt(ALPHABET.length)];
                if (STABLE.get(c)) {
                    value.appendCodePoint(c);
                }
            }
            values.add(value.toString());
        }
        // values of the real patterns
        values.addAll(List.of("mcr-abc:x", "mcr-:x", "ab:c:d", "de-DE", "en", "0000-0002-1825-0097",
            "0000-0002-1825-009X", "2026-12-16", "2026-1", "+12", "-0", "abc", "abcabc", "aaa", "aa"));
        return values;
    }

    private static BitSet stableCharacters() {
        List<RegularExpression> xerces = new ArrayList<>();
        List<Pattern> java = new ArrayList<>();
        for (String category : CATEGORIES) {
            xerces.add(new RegularExpression("\\p{" + category + "}", "X"));
            java.add(Pattern.compile("\\p{" + category + "}"));
        }
        // Xerces has own tables for \d and \w
        xerces.add(new RegularExpression("\\d", "X"));
        java.add(Pattern.compile("\\p{Nd}"));
        xerces.add(new RegularExpression("\\w", "X"));
        java.add(Pattern.compile("[^\\p{P}\\p{Z}\\p{C}]"));
        BitSet stable = new BitSet();
        for (int c = 0; c <= Character.MAX_CODE_POINT; c++) {
            if (Character.isSurrogate((char) c) && c < 0x10000 || c > 0x10000 && c % 97 != 0) {
                // surrogates aren't characters; beyond the BMP a sample
                continue;
            }
            String value = Character.toString(c);
            boolean same = true;
            for (int i = 0; i < xerces.size() && same; i++) {
                same = xerces.get(i).matches(value) == java.get(i).matcher(value).matches();
            }
            stable.set(c, same);
        }
        return stable;
    }

    private static String escape(String value) {
        StringBuilder result = new StringBuilder();
        value.codePoints().forEach(c -> result.append(c >= 0x20 && c < 0x7F ? Character.toString(c)
            : String.format("\\u{%X}", c)));
        return result.toString();
    }

}
