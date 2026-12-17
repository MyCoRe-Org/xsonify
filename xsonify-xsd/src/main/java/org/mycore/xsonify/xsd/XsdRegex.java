package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.xerces.util.XMLChar;

/**
 * Translates regular expressions of XML Schema ({@code xs:pattern}) into regular expressions of ECMAScript, the
 * dialect of the {@code pattern} keyword of JSON Schema. The result is meant for the {@code u} flag, which JSON
 * Schema validators like Ajv use, and is also a valid {@link java.util.regex.Pattern} with the same meaning.
 * <p>
 * The dialects differ, so a pattern isn't copied:
 * </p>
 * <ul>
 *     <li>A regular expression of XML Schema matches the whole value, so the result is anchored with
 *     {@code ^(?:...)$}. {@code ^} and {@code $} are ordinary characters in XML Schema and are escaped.</li>
 *     <li>{@code .}, {@code \s}, {@code \d} and {@code \w} have other meanings in ECMAScript and are written as
 *     classes: e.g. {@code \d} is every decimal digit of Unicode ({@code \p{Nd}}), not only {@code [0-9]}. Like
 *     Xerces, {@code .} matches neither line nor paragraph separators.</li>
 *     <li>{@code \i} and {@code \c}, the characters of XML names, are written as the ranges Xerces checks.</li>
 *     <li>Subtractions of character classes ({@code [a-z-[aeiou]]}) are written with a negative lookahead
 *     ({@code (?:(?![aeiou])[a-z])}), complements inside a class ({@code [\Sa]}) as alternatives which don't
 *     overlap, so a repetition doesn't backtrack exponentially.</li>
 *     <li>Unicode blocks ({@code \p{IsBasicLatin}}) are written as their ranges: the blocks of XML Schema 1.0, as
 *     Xerces checks them.</li>
 * </ul>
 * <p>
 * Categories ({@code \p{L}}, also in {@code \d} and {@code \w}) are checked with the Unicode version of the engine
 * which runs the result. Xerces checks categories only in the BMP, {@code \d} and {@code \w} with own tables of an
 * old Unicode version: a character added to Unicode later, or one beyond the BMP, can be in a category for the result
 * and not for Xerces, and the other way round.
 * </p>
 * <p>
 * A pattern which isn't a valid regular expression of XML Schema, or which names a category or block of a later
 * version of XML Schema, can't be translated.
 * </p>
 */
public final class XsdRegex {

    // the general categories of XML Schema, and Cs, which Xerces knows too; ECMAScript and Java know them by the same
    // names
    private static final Set<String> CATEGORIES = Set.of("L", "Lu", "Ll", "Lt", "Lm", "Lo", "M", "Mn", "Mc", "Me",
        "N", "Nd", "Nl", "No", "P", "Pc", "Pd", "Ps", "Pe", "Pi", "Pf", "Po", "Z", "Zs", "Zl", "Zp", "S", "Sm", "Sc",
        "Sk", "So", "C", "Cc", "Cf", "Co", "Cn", "Cs");

    // characters with a meaning outside a class, in ECMAScript or XML Schema
    private static final String META_OUTSIDE = "^$\\.*+?()[]{}|";

    // characters with a meaning inside a class, besides &
    private static final String META_INSIDE = "\\]-[^";

    // characters which follow a backslash to stand for themselves in XML Schema
    private static final String SINGLE_CHAR_ESCAPES = "\\|.?*+(){}-[]^";

    private static final String SPACE = " \\t\\n\\r";

    private static final String SPACES = "[" + SPACE + "]*";

    // like Xerces, which leaves out the line and paragraph separators too
    private static final String DOT = "[^\\n\\r\\u2028\\u2029]";

    private static final String NOT_WORD = "\\p{P}\\p{Z}\\p{C}";

    /**
     * The blocks of XML Schema 1.0 ({@code \p{IsBasicLatin}}) with their ranges, as Xerces checks them: the blocks of
     * Unicode 3.1, with the ranges of the specification. They differ from the current blocks of Unicode, e.g.
     * {@code PrivateUse} also has the private use planes, and {@code Specials} has U+FEFF.
     */
    private static final Map<String, int[]> BLOCKS = Map.ofEntries(
        Map.entry("BasicLatin", new int[] { 0x0000, 0x007F }),
        Map.entry("Latin-1Supplement", new int[] { 0x0080, 0x00FF }),
        Map.entry("LatinExtended-A", new int[] { 0x0100, 0x017F }),
        Map.entry("LatinExtended-B", new int[] { 0x0180, 0x024F }),
        Map.entry("IPAExtensions", new int[] { 0x0250, 0x02AF }),
        Map.entry("SpacingModifierLetters", new int[] { 0x02B0, 0x02FF }),
        Map.entry("CombiningDiacriticalMarks", new int[] { 0x0300, 0x036F }),
        Map.entry("Greek", new int[] { 0x0370, 0x03FF }),
        Map.entry("Cyrillic", new int[] { 0x0400, 0x04FF }),
        Map.entry("Armenian", new int[] { 0x0530, 0x058F }),
        Map.entry("Hebrew", new int[] { 0x0590, 0x05FF }),
        Map.entry("Arabic", new int[] { 0x0600, 0x06FF }),
        Map.entry("Syriac", new int[] { 0x0700, 0x074F }),
        Map.entry("Thaana", new int[] { 0x0780, 0x07BF }),
        Map.entry("Devanagari", new int[] { 0x0900, 0x097F }),
        Map.entry("Bengali", new int[] { 0x0980, 0x09FF }),
        Map.entry("Gurmukhi", new int[] { 0x0A00, 0x0A7F }),
        Map.entry("Gujarati", new int[] { 0x0A80, 0x0AFF }),
        Map.entry("Oriya", new int[] { 0x0B00, 0x0B7F }),
        Map.entry("Tamil", new int[] { 0x0B80, 0x0BFF }),
        Map.entry("Telugu", new int[] { 0x0C00, 0x0C7F }),
        Map.entry("Kannada", new int[] { 0x0C80, 0x0CFF }),
        Map.entry("Malayalam", new int[] { 0x0D00, 0x0D7F }),
        Map.entry("Sinhala", new int[] { 0x0D80, 0x0DFF }),
        Map.entry("Thai", new int[] { 0x0E00, 0x0E7F }),
        Map.entry("Lao", new int[] { 0x0E80, 0x0EFF }),
        Map.entry("Tibetan", new int[] { 0x0F00, 0x0FFF }),
        Map.entry("Myanmar", new int[] { 0x1000, 0x109F }),
        Map.entry("Georgian", new int[] { 0x10A0, 0x10FF }),
        Map.entry("HangulJamo", new int[] { 0x1100, 0x11FF }),
        Map.entry("Ethiopic", new int[] { 0x1200, 0x137F }),
        Map.entry("Cherokee", new int[] { 0x13A0, 0x13FF }),
        Map.entry("UnifiedCanadianAboriginalSyllabics", new int[] { 0x1400, 0x167F }),
        Map.entry("Ogham", new int[] { 0x1680, 0x169F }),
        Map.entry("Runic", new int[] { 0x16A0, 0x16FF }),
        Map.entry("Khmer", new int[] { 0x1780, 0x17FF }),
        Map.entry("Mongolian", new int[] { 0x1800, 0x18AF }),
        Map.entry("LatinExtendedAdditional", new int[] { 0x1E00, 0x1EFF }),
        Map.entry("GreekExtended", new int[] { 0x1F00, 0x1FFF }),
        Map.entry("GeneralPunctuation", new int[] { 0x2000, 0x206F }),
        Map.entry("SuperscriptsandSubscripts", new int[] { 0x2070, 0x209F }),
        Map.entry("CurrencySymbols", new int[] { 0x20A0, 0x20CF }),
        Map.entry("CombiningMarksforSymbols", new int[] { 0x20D0, 0x20FF }),
        Map.entry("LetterlikeSymbols", new int[] { 0x2100, 0x214F }),
        Map.entry("NumberForms", new int[] { 0x2150, 0x218F }),
        Map.entry("Arrows", new int[] { 0x2190, 0x21FF }),
        Map.entry("MathematicalOperators", new int[] { 0x2200, 0x22FF }),
        Map.entry("MiscellaneousTechnical", new int[] { 0x2300, 0x23FF }),
        Map.entry("ControlPictures", new int[] { 0x2400, 0x243F }),
        Map.entry("OpticalCharacterRecognition", new int[] { 0x2440, 0x245F }),
        Map.entry("EnclosedAlphanumerics", new int[] { 0x2460, 0x24FF }),
        Map.entry("BoxDrawing", new int[] { 0x2500, 0x257F }),
        Map.entry("BlockElements", new int[] { 0x2580, 0x259F }),
        Map.entry("GeometricShapes", new int[] { 0x25A0, 0x25FF }),
        Map.entry("MiscellaneousSymbols", new int[] { 0x2600, 0x26FF }),
        Map.entry("Dingbats", new int[] { 0x2700, 0x27BF }),
        Map.entry("BraillePatterns", new int[] { 0x2800, 0x28FF }),
        Map.entry("CJKRadicalsSupplement", new int[] { 0x2E80, 0x2EFF }),
        Map.entry("KangxiRadicals", new int[] { 0x2F00, 0x2FDF }),
        Map.entry("IdeographicDescriptionCharacters", new int[] { 0x2FF0, 0x2FFF }),
        Map.entry("CJKSymbolsandPunctuation", new int[] { 0x3000, 0x303F }),
        Map.entry("Hiragana", new int[] { 0x3040, 0x309F }),
        Map.entry("Katakana", new int[] { 0x30A0, 0x30FF }),
        Map.entry("Bopomofo", new int[] { 0x3100, 0x312F }),
        Map.entry("HangulCompatibilityJamo", new int[] { 0x3130, 0x318F }),
        Map.entry("Kanbun", new int[] { 0x3190, 0x319F }),
        Map.entry("BopomofoExtended", new int[] { 0x31A0, 0x31BF }),
        Map.entry("EnclosedCJKLettersandMonths", new int[] { 0x3200, 0x32FF }),
        Map.entry("CJKCompatibility", new int[] { 0x3300, 0x33FF }),
        Map.entry("CJKUnifiedIdeographsExtensionA", new int[] { 0x3400, 0x4DB5 }),
        Map.entry("CJKUnifiedIdeographs", new int[] { 0x4E00, 0x9FFF }),
        Map.entry("YiSyllables", new int[] { 0xA000, 0xA48F }),
        Map.entry("YiRadicals", new int[] { 0xA490, 0xA4CF }),
        Map.entry("HangulSyllables", new int[] { 0xAC00, 0xD7A3 }),
        Map.entry("PrivateUse", new int[] { 0xE000, 0xF8FF, 0xF0000, 0xFFFFD, 0x100000, 0x10FFFD }),
        Map.entry("CJKCompatibilityIdeographs", new int[] { 0xF900, 0xFAFF }),
        Map.entry("AlphabeticPresentationForms", new int[] { 0xFB00, 0xFB4F }),
        Map.entry("ArabicPresentationForms-A", new int[] { 0xFB50, 0xFDFF }),
        Map.entry("CombiningHalfMarks", new int[] { 0xFE20, 0xFE2F }),
        Map.entry("CJKCompatibilityForms", new int[] { 0xFE30, 0xFE4F }),
        Map.entry("SmallFormVariants", new int[] { 0xFE50, 0xFE6F }),
        Map.entry("ArabicPresentationForms-B", new int[] { 0xFE70, 0xFEFE }),
        Map.entry("Specials", new int[] { 0xFEFF, 0xFEFF, 0xFFF0, 0xFFFD }),
        Map.entry("HalfwidthandFullwidthForms", new int[] { 0xFF00, 0xFFEF }),
        Map.entry("OldItalic", new int[] { 0x10300, 0x1032F }),
        Map.entry("Gothic", new int[] { 0x10330, 0x1034F }),
        Map.entry("Deseret", new int[] { 0x10400, 0x1044F }),
        Map.entry("ByzantineMusicalSymbols", new int[] { 0x1D000, 0x1D0FF }),
        Map.entry("MusicalSymbols", new int[] { 0x1D100, 0x1D1FF }),
        Map.entry("MathematicalAlphanumericSymbols", new int[] { 0x1D400, 0x1D7FF }),
        Map.entry("CJKUnifiedIdeographsExtensionB", new int[] { 0x20000, 0x2A6D6 }),
        Map.entry("CJKCompatibilityIdeographsSupplement", new int[] { 0x2F800, 0x2FA1F }),
        Map.entry("Tags", new int[] { 0xE0000, 0xE007F }));

    private XsdRegex() {
    }

    /**
     * Translates a regular expression of XML Schema.
     *
     * @param xsdRegex the regular expression of XML Schema
     * @return the anchored regular expression of ECMAScript, or empty if it can't be translated
     */
    public static Optional<String> toEcmaScript(String xsdRegex) {
        return toEcmaScript(List.of(xsdRegex));
    }

    /**
     * Translates regular expressions of XML Schema which a value must all match, like the patterns of
     * {@link XsdSimpleTypeDefinition#getPatterns()}, into one regular expression: all but the last are lookaheads. A
     * pattern which can't be translated is left out, so the result can match values which don't match all patterns.
     *
     * @param xsdRegexes the regular expressions of XML Schema
     * @return the anchored regular expression of ECMAScript, or empty if no pattern can be translated
     */
    public static Optional<String> toEcmaScript(List<String> xsdRegexes) {
        return toEcmaScript(xsdRegexes, false);
    }

    /**
     * Translates regular expressions of XML Schema which a value must all match, like
     * {@link #toEcmaScript(List)}, optionally allowing whitespace around the value. XML Schema checks the patterns of
     * a type whose {@code xs:whiteSpace} facet is {@code collapse} after removing the whitespace around the value,
     * e.g. {@code " de"} is a valid {@code xs:language}. (Runs of whitespace inside the value, which XML Schema
     * collapses into one space, are still checked as written.)
     *
     * @param xsdRegexes            the regular expressions of XML Schema
     * @param surroundingWhitespace true to allow spaces, tabs and line breaks before and after the value
     * @return the anchored regular expression of ECMAScript, or empty if no pattern can be translated
     */
    public static Optional<String> toEcmaScript(List<String> xsdRegexes, boolean surroundingWhitespace) {
        return toEcmaScriptAlternative(xsdRegexes, surroundingWhitespace).map(alternative -> "^" + alternative + "$");
    }

    /**
     * Translates regular expressions of XML Schema like {@link #toEcmaScript(List, boolean)}, but without the anchors:
     * the result is an alternative of a larger regular expression which ends where the value ends, like {@code A} in
     * {@code ^(?:A|B)$}. Its lookaheads look up to the end of the value.
     *
     * @param xsdRegexes            the regular expressions of XML Schema
     * @param surroundingWhitespace true to allow spaces, tabs and line breaks before and after the value
     * @return the regular expression of ECMAScript, not anchored, or empty if no pattern can be translated
     */
    public static Optional<String> toEcmaScriptAlternative(List<String> xsdRegexes, boolean surroundingWhitespace) {
        List<String> translated = new ArrayList<>();
        for (String xsdRegex : xsdRegexes) {
            try {
                translated.add(new Translator(xsdRegex).translate());
            } catch (IllegalArgumentException untranslatable) {
                // left out
            }
        }
        if (translated.isEmpty()) {
            return Optional.empty();
        }
        String space = surroundingWhitespace ? SPACES : "";
        StringBuilder result = new StringBuilder(space);
        for (int i = 0; i < translated.size() - 1; i++) {
            result.append("(?=(?:").append(translated.get(i)).append(')').append(space).append("$)");
        }
        result.append("(?:").append(translated.getLast()).append(')').append(space);
        return Optional.of(result.toString());
    }

    /**
     * Returns a regular expression of ECMAScript which matches a value literally, not anchored, e.g. {@code a\.b} for
     * {@code a.b}.
     *
     * @param value the value
     * @return the regular expression
     */
    public static String quote(String value) {
        StringBuilder result = new StringBuilder();
        value.codePoints().forEach(c -> result.append(escapeOutside(c)));
        return result.toString();
    }

    /**
     * Allows spaces, tabs and line breaks around a regular expression, as {@link #toEcmaScript(List, boolean)} does
     * for the patterns of a type which collapses whitespace.
     *
     * @param regex the regular expression of ECMAScript, not anchored
     * @return the regular expression with optional whitespace before and after it
     */
    public static String withSurroundingWhitespace(String regex) {
        return SPACES + "(?:" + regex + ")" + SPACES;
    }

    /**
     * Translates one regular expression. Throws {@link IllegalArgumentException} if it can't.
     */
    private static final class Translator {

        private final String regex;

        private final int[] chars;

        private int pos;

        Translator(String regex) {
            this.regex = regex;
            this.chars = regex.codePoints().toArray();
        }

        String translate() {
            String result = regExp();
            if (pos < chars.length) {
                throw error("unexpected '" + Character.toString(chars[pos]) + "'");
            }
            return result;
        }

        // regExp ::= branch ( '|' branch )*
        private String regExp() {
            StringBuilder result = new StringBuilder(branch());
            while (peek() == '|') {
                pos++;
                result.append('|').append(branch());
            }
            return result.toString();
        }

        // branch ::= piece*
        private String branch() {
            StringBuilder result = new StringBuilder();
            while (pos < chars.length && peek() != '|' && peek() != ')') {
                result.append(piece());
            }
            return result.toString();
        }

        // piece ::= atom quantifier?
        private String piece() {
            String atom = atom();
            int c = peek();
            if (c == '?' || c == '*' || c == '+') {
                pos++;
                return atom + Character.toString(c);
            }
            if (c == '{') {
                return atom + quantity();
            }
            return atom;
        }

        // '{' quantity '}' with quantity ::= n | n ',' | n ',' m
        private String quantity() {
            pos++;
            String min = digits();
            if (min.isEmpty()) {
                throw error("quantity without a minimum");
            }
            String max = null;
            if (peek() == ',') {
                pos++;
                max = digits();
            }
            expect('}');
            if (max != null && !max.isEmpty() && Long.parseLong(max) < Long.parseLong(min)) {
                throw error("maximum less than minimum");
            }
            return "{" + min + (max != null ? "," + max : "") + "}";
        }

        private String digits() {
            int start = pos;
            while (pos < chars.length && chars[pos] >= '0' && chars[pos] <= '9') {
                pos++;
            }
            return new String(chars, start, pos - start);
        }

        // atom ::= normalChar | charClass | '(' regExp ')'
        private String atom() {
            int c = next();
            switch (c) {
                case '(' -> {
                    String group = regExp();
                    expect(')');
                    return "(?:" + group + ")";
                }
                case '[' -> {
                    return charClassExpr();
                }
                case '.' -> {
                    return DOT;
                }
                case '\\' -> {
                    int escaped = next();
                    int single = singleCharEscape(escaped);
                    if (single >= 0) {
                        return escapeOutside(single);
                    }
                    if (escaped < 0x7F && !Character.isLetterOrDigit(escaped) && escaped > 0x20) {
                        // Xerces takes any ASCII punctuation after a backslash as the character itself
                        return escapeOutside(escaped);
                    }
                    CharSet set = new CharSet();
                    multiCharEscape(escaped, set);
                    return set.toRegex(false);
                }
                case '?', '*', '+', '{', '}', ']', ')', '|' -> throw error("unexpected '" + Character.toString(c)
                    + "'");
                default -> {
                    return escapeOutside(c);
                }
            }
        }

        // charClassExpr ::= '[' charGroup ']', after the '['
        private String charClassExpr() {
            boolean negated = false;
            if (peek() == '^') {
                pos++;
                negated = true;
            }
            CharSet set = new CharSet();
            String subtrahend = null;
            boolean first = true;
            while (true) {
                int c = next();
                if (c == ']' && !first) {
                    break;
                }
                if (c == '-' && peek() == '[' && !first) {
                    pos++;
                    subtrahend = charClassExpr();
                    expect(']');
                    break;
                }
                if (c == '[' || c == ']') {
                    throw error("unescaped '" + Character.toString(c) + "' in a character class");
                }
                first = false;
                int start;
                if (c == '\\') {
                    int escaped = next();
                    start = singleCharEscape(escaped);
                    if (start < 0) {
                        multiCharEscape(escaped, set);
                        continue;
                    }
                } else {
                    start = c;
                }
                // a range, unless the '-' is the last character or starts a subtraction
                if (peek() == '-' && peek(1) != ']' && peek(1) != '[' && peek(1) != -1) {
                    pos++;
                    int end = next();
                    if (end == '\\') {
                        end = singleCharEscape(next());
                        if (end < 0) {
                            throw error("a range can't end with a multi-character escape");
                        }
                    } else if (end == '[') {
                        throw error("unescaped '[' in a character class");
                    }
                    if (end < start) {
                        throw error("range out of order");
                    }
                    set.addRange(start, end);
                } else {
                    set.addChar(start);
                }
            }
            String group = set.toRegex(negated);
            if (subtrahend == null) {
                return group;
            }
            return "(?:(?!" + subtrahend + ")" + group + ")";
        }

        /**
         * @return the character of a single-character escape (without the backslash), or -1 if it is another escape
         */
        private int singleCharEscape(int escaped) {
            return switch (escaped) {
                case 'n' -> '\n';
                case 'r' -> '\r';
                case 't' -> '\t';
                default -> SINGLE_CHAR_ESCAPES.indexOf(escaped) >= 0 ? escaped : -1;
            };
        }

        /**
         * Adds a multi-character escape, a category or a block (without the backslash) to the set. Single-character
         * escapes are handled before.
         */
        private void multiCharEscape(int escaped, CharSet set) {
            switch (escaped) {
                case 's' -> set.items.append(SPACE);
                case 'S' -> set.complements.add(SPACE);
                case 'd' -> set.items.append("\\p{Nd}");
                case 'D' -> set.items.append("\\P{Nd}");
                case 'w' -> set.complements.add(NOT_WORD);
                case 'W' -> set.items.append(NOT_WORD);
                case 'i' -> set.items.append(NameChars.INITIAL);
                case 'I' -> set.complements.add(NameChars.INITIAL);
                case 'c' -> set.items.append(NameChars.NAME);
                case 'C' -> set.complements.add(NameChars.NAME);
                case 'p', 'P' -> property(escaped == 'P', set);
                default -> throw error("unknown escape '\\" + Character.toString(escaped) + "'");
            }
        }

        // catEsc ::= '\p{' charProp '}', complEsc ::= '\P{' charProp '}', after the 'p' or 'P'
        private void property(boolean complement, CharSet set) {
            expect('{');
            int start = pos;
            while (pos < chars.length && chars[pos] != '}') {
                pos++;
            }
            String name = new String(chars, start, pos - start);
            expect('}');
            if (CATEGORIES.contains(name)) {
                set.items.append(complement ? "\\P{" : "\\p{").append(name).append('}');
                return;
            }
            if (!name.startsWith("Is") || !name.substring(2).matches("[a-zA-Z0-9-]+")) {
                throw error("unknown category '" + name + "'");
            }
            int[] blockRanges = BLOCKS.get(name.substring(2));
            if (blockRanges == null) {
                throw error("unknown block '" + name + "'");
            }
            StringBuilder ranges = new StringBuilder();
            for (int i = 0; i < blockRanges.length; i += 2) {
                ranges.append(range(blockRanges[i], blockRanges[i + 1]));
            }
            if (complement) {
                set.complements.add(ranges.toString());
            } else {
                set.items.append(ranges);
            }
        }

        private int peek() {
            return peek(0);
        }

        private int peek(int ahead) {
            return pos + ahead < chars.length ? chars[pos + ahead] : -1;
        }

        private int next() {
            if (pos >= chars.length) {
                throw error("unexpected end");
            }
            return chars[pos++];
        }

        private void expect(int c) {
            if (next() != c) {
                pos--;
                throw error("'" + Character.toString(c) + "' expected");
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at " + pos + " in pattern '" + regex + "'");
        }

    }

    /**
     * A set of characters: the union of the characters of a class ({@link #items}, the body of a class of
     * ECMAScript) and the complements of other sets ({@link #complements}, bodies of classes).
     */
    private static final class CharSet {

        private final StringBuilder items = new StringBuilder();

        private final List<String> complements = new ArrayList<>();

        void addChar(int c) {
            items.append(escapeInside(c));
        }

        void addRange(int start, int end) {
            items.append(range(start, end));
        }

        /**
         * @param negated true for all characters which aren't in the set
         * @return the set as an atom of a regular expression
         */
        String toRegex(boolean negated) {
            if (complements.isEmpty()) {
                if (!negated && items.toString().matches("\\\\[pP]\\{[A-Za-z]+}")) {
                    return items.toString();
                }
                return (negated ? "[^" : "[") + items + "]";
            }
            if (negated && items.isEmpty() && complements.size() == 1) {
                return "[" + complements.getFirst() + "]";
            }
            if (!negated) {
                // P | not Y1 | not Y2 ...: each alternative leaves out the characters of the ones before, so a
                // character matches only one; overlapping alternatives backtrack exponentially in a repetition
                List<String> alternatives = new ArrayList<>();
                StringBuilder before = new StringBuilder();
                if (!items.isEmpty()) {
                    alternatives.add("[" + items + "]");
                    before.append("(?![").append(items).append("])");
                }
                for (String complement : complements) {
                    alternatives.add(before + "[^" + complement + "]");
                    before.append("(?=[").append(complement).append("])");
                }
                return alternatives.size() == 1 ? alternatives.getFirst()
                    : "(?:" + String.join("|", alternatives) + ")";
            }
            // not P and Y1 and Y2 ...: lookaheads, then the last set consumes the character
            StringBuilder result = new StringBuilder("(?:");
            if (!items.isEmpty()) {
                result.append("(?![").append(items).append("])");
            }
            for (int i = 0; i < complements.size() - 1; i++) {
                result.append("(?=[").append(complements.get(i)).append("])");
            }
            return result.append('[').append(complements.getLast()).append("])").toString();
        }

    }

    private static String range(int start, int end) {
        if (start == end) {
            return escapeInside(start);
        }
        return escapeInside(start) + "-" + escapeInside(end);
    }

    private static String escapeOutside(int c) {
        return META_OUTSIDE.indexOf(c) >= 0 ? "\\" + (char) c : literal(c);
    }

    private static String escapeInside(int c) {
        if (c == '&') {
            // Java reads && in a class as an intersection, and \& is no valid escape in ECMAScript with the u flag
            return "\\u0026";
        }
        return META_INSIDE.indexOf(c) >= 0 ? "\\" + (char) c : literal(c);
    }

    /**
     * A character as it is written in a regular expression: letters, digits, marks and visible ASCII as themselves,
     * other characters of the BMP as {@code \}{@code uXXXX}. Characters beyond the BMP are written as themselves,
     * because ECMAScript (with the {@code u} flag) and Java escape them differently.
     */
    private static String literal(int c) {
        if (c > 0xFFFF || (c > 0x20 && c < 0x7F) || Character.isLetterOrDigit(c) || isMark(c)) {
            return Character.toString(c);
        }
        return String.format(Locale.ROOT, "\\u%04X", c);
    }

    private static boolean isMark(int c) {
        int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
            || type == Character.ENCLOSING_MARK;
    }

    /**
     * The characters of {@code \i} and {@code \c}: the ones Xerces checks, the names of XML 1.0 (fourth edition),
     * only in the BMP.
     */
    private static final class NameChars {

        static final String INITIAL = ranges(true);

        static final String NAME = ranges(false);

        private static String ranges(boolean initial) {
            StringBuilder result = new StringBuilder();
            int start = -1;
            for (int c = 0; c <= 0x10000; c++) {
                boolean in = c < 0x10000 && (initial ? XMLChar.isNameStart(c) : XMLChar.isName(c));
                if (in && start < 0) {
                    start = c;
                } else if (!in && start >= 0) {
                    result.append(range(start, c - 1));
                    start = -1;
                }
            }
            return result.toString();
        }

    }

}
