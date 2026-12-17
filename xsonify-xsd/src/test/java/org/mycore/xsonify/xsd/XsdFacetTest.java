package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition.Facet;

/**
 * Tests the facets and enumerations of simple types, set by the type itself or inherited.
 */
public class XsdFacetTest {

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("facetTest.xsd");
    }

    @Test
    public void enumeration() {
        assertEquals(List.of("red", "green", "blue"), type("color").getEnumeration());
        // inherited
        assertEquals(List.of("red", "green", "blue"), type("shortColor").getEnumeration());
        assertEquals("4", type("shortColor").getFacet(Facet.MAX_LENGTH));
        // restricted
        assertEquals(List.of("red"), type("warmColor").getEnumeration());
        // anonymous type
        assertEquals(List.of("x"), type("anonymous").getEnumeration());
        assertTrue(type("string").getEnumeration().isEmpty());
        // as written in the schema
        assertEquals(List.of("01.50", "2"), type("rating").getEnumeration());
    }

    @Test
    public void bounds() {
        XsdSimpleTypeDefinition percent = type("percent");
        assertEquals("0", percent.getFacet(Facet.MIN_INCLUSIVE));
        assertEquals("100", percent.getFacet(Facet.MAX_INCLUSIVE));
        assertNull(percent.getFacet(Facet.MIN_EXCLUSIVE));

        // minInclusive inherited, maxInclusive overridden
        XsdSimpleTypeDefinition smallPercent = type("smallPercent");
        assertEquals("0", smallPercent.getFacet(Facet.MIN_INCLUSIVE));
        assertEquals("10", smallPercent.getFacet(Facet.MAX_INCLUSIVE));

        XsdSimpleTypeDefinition positiveDecimal = type("positiveDecimal");
        // the canonical form
        assertEquals("0.0", positiveDecimal.getFacet(Facet.MIN_EXCLUSIVE));
        assertEquals("1.0", positiveDecimal.getFacet(Facet.MAX_EXCLUSIVE));
        assertNull(positiveDecimal.getFacet(Facet.MIN_INCLUSIVE));

        // facets of a built-in type
        XsdSimpleTypeDefinition xsByte = type("byte");
        assertEquals("-128", xsByte.getFacet(Facet.MIN_INCLUSIVE));
        assertEquals("127", xsByte.getFacet(Facet.MAX_INCLUSIVE));
    }

    @Test
    public void length() {
        assertEquals("3", type("code").getFacet(Facet.LENGTH));
        assertNull(type("code").getFacet(Facet.MAX_LENGTH));
        // a list counts its items
        XsdSimpleTypeDefinition twoColors = type("twoColors");
        assertEquals(XsdSimpleTypeDefinition.Variety.LIST, twoColors.getVariety());
        assertEquals("1", twoColors.getFacet(Facet.MIN_LENGTH));
        assertEquals("2", twoColors.getFacet(Facet.MAX_LENGTH));
        assertEquals(List.of("red", "green", "blue"), twoColors.getItemType().getEnumeration());
    }

    @Test
    public void noFacets() {
        XsdSimpleTypeDefinition string = type("string");
        for (Facet facet : Facet.values()) {
            assertNull(string.getFacet(facet), facet.name());
        }
    }

    @Test
    public void patterns() {
        // the alternatives of one step are joined
        assertEquals(List.of("\\d{13}|\\d{4}-\\d{3}[\\dX]"), type("isbnOrIssn").getPatterns());
        // each step adds one pattern
        List<String> issn = type("issn").getPatterns();
        assertEquals(2, issn.size());
        assertTrue(issn.contains(".*-.*"));
        assertTrue(issn.contains("\\d{13}|\\d{4}-\\d{3}[\\dX]"));
        // built-in types: a pattern facet or a pattern Xerces checks without a facet
        // xs:NCName with the pattern of xs:Name it is derived from
        assertEquals(List.of("\\i\\c*", "[\\i-[:]][\\c-[:]]*"), type("ncName").getPatterns());
        assertEquals(1, type("language").getPatterns().size());
        // not reported by Xerces for xs:ID, taken from xs:NCName
        assertEquals(List.of("\\i\\c*", "[\\i-[:]][\\c-[:]]*"), type("id").getPatterns());
        assertTrue(type("string").getPatterns().isEmpty());
    }

    @Test
    public void valid() {
        // the inherited enumeration has green, but it is too long
        assertTrue(type("shortColor").isValid("red"));
        assertFalse(type("shortColor").isValid("green"));
        assertFalse(type("color").isValid("yellow"));
        // a pattern of a step and of the step before
        assertTrue(type("issn").isValid("1234-567X"));
        assertFalse(type("issn").isValid("1234567890123"));
        // after collapsing whitespace
        assertTrue(type("language").isValid(" de-DE "));
        assertFalse(type("ncName").isValid("a:b"));
        // a list
        assertTrue(type("twoColors").isValid("red blue"));
        assertFalse(type("twoColors").isValid("red blue green"));
    }

    @Test
    public void whiteSpace() {
        assertEquals(XsdSimpleTypeDefinition.WhiteSpace.PRESERVE, type("string").getWhiteSpace());
        assertEquals(XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE, type("language").getWhiteSpace());
        // inherited
        assertEquals(XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE, type("id").getWhiteSpace());
        assertEquals(XsdSimpleTypeDefinition.WhiteSpace.REPLACE, type("normalized").getWhiteSpace());
    }

    @Test
    public void normalize() {
        String value = "\t a \r\n  b \n";
        assertEquals(value, type("string").normalize(value));
        assertEquals("  a     b  ", type("normalized").normalize(value));
        assertEquals("a b", type("language").normalize(value));
        assertEquals("", type("language").normalize(" \n "));
        assertEquals("ab", XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE.apply("ab"));
        assertEquals("a b", XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE.apply("a\tb"));
    }

    @Test
    public void normalizeUnionMemberWhichFails() {
        // Xerces' Base64 decoder throws an ArrayIndexOutOfBoundsException for a non-ASCII character
        assertEquals(" Maß= ", type("base64OrString").normalize(" Maß= "));
        assertEquals("TWE=", type("base64OrString").normalize(" TWE= "));
    }

    @Test
    public void normalizeUnionWithQName() {
        // a QName can't have a space, so the value is a string: without namespaces only the form is checked
        assertEquals(" a  b ", type("qNameOrString").normalize(" a  b "));
        assertEquals("x:a", type("qNameOrString").normalize(" x:a "));
        assertEquals(" x:a:b ", type("qNameOrString").normalize(" x:a:b "));
        // a list of QNames, and a QName in a nested union
        assertEquals("a x:b", type("qNamesOrString").normalize(" a  x:b "));
        assertEquals(" a; b ", type("qNamesOrString").normalize(" a; b "));
        assertEquals(" a  b ", type("nestedQNameOrString").normalize(" a  b "));
        assertEquals("x:a", type("nestedQNameOrString").normalize(" x:a "));
        // an enumeration of QNames compares namespaces, which aren't known for a prefix: the string member keeps
        // the value
        assertEquals(" xs:a ", type("qNameEnumerationOrString").normalize(" xs:a "));
        // unless all member types collapse whitespace
        assertEquals("xs:a", type("qNameEnumerationOrInt").normalize(" xs:a "));
        assertEquals("a b", type("qNameEnumerationOrInt").normalize(" a  b "));
        // isValid still takes values of types which need namespaces as valid
        assertTrue(type("qNameOrString").isValid(" a  b "));
    }

    @Test
    public void attribute() {
        XsdElementDeclaration root = xsd.getGlobalElementDeclaration(name("root"));
        XsdSimpleTypeDefinition unit = root.getAttribute(name("unit")).getType();
        assertEquals("100", unit.getFacet(Facet.MAX_INCLUSIVE));
    }

    private static XsdSimpleTypeDefinition type(String childName) {
        XsdElementDeclaration root = xsd.getGlobalElementDeclaration(name("root"));
        return root.getChildElements(name(childName)).getFirst().getSimpleContentType();
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, "");
    }

}
