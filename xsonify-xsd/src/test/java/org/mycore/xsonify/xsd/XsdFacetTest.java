package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
