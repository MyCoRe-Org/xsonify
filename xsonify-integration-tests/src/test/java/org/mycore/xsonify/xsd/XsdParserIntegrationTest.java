package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlPath;

/**
 * Tests the declaration model {@link XsdParser} builds: imports, includes, redefines, references, derivations and
 * attributes of the test schemas.
 */
public class XsdParserIntegrationTest extends XsdBaseTest {

    private static final String XS = "http://www.w3.org/2001/XMLSchema";

    @Test
    public void parse() throws Exception {
        for (String schemaLocation : List.of("test.xsd", "elementTest.xsd", "circularTest.xsd",
            "restrictionTest.xsd", "extensionTest.xsd", "includeCircleTestA.xsd", "includeCircleRedefineTest.xsd",
            "includeReferenceTestA.xsd", "attributeTest.xsd", "orderTest.xsd", "mods-3-8.xsd", "datamodel-mods.xsd",
            "datamodel-jpjournal.xsd", "MCRCondition.xsd")) {
            Xsd xsd = getXsd(schemaLocation);
            assertFalse(xsd.getGlobalElementDeclarations().isEmpty(), schemaLocation);
            assertTrue(xsd.getElementDeclarations().containsAll(xsd.getGlobalElementDeclarations()), schemaLocation);
            assertEquals(schemaLocation, xsd.getDocumentMap().keySet().iterator().next());
        }
    }

    @Test
    public void documentMap() throws Exception {
        Xsd xsd = getXsd("test.xsd");
        // imports, includes and the documents they import or include in turn
        assertTrue(xsd.getDocumentMap().keySet().containsAll(List.of("test.xsd", "elementTest.xsd",
            "circularTest.xsd", "includeCircleTestA.xsd", "includeCircleTestB.xsd", "sameNameTestA.xsd",
            "sameNameTestB.xsd", "simpleElement.xsd")));
        assertEquals("https://test.com/circular", xsd.collectNamespaces("ct").iterator().next().uri());
    }

    @Test
    public void elementTest() throws Exception {
        Xsd xsd = getXsd("elementTest.xsd");
        XsdElementDeclaration deepTest = global(xsd, "deepTest", "https://test.com/element");
        assertEquals(List.of("l_1_1", "l_2_1"), childNames(deepTest));
        assertTrue(deepTest.isRepeatable(name("l_1_1", "https://test.com/element")));

        XsdElementDeclaration l12 = path(xsd, "/et:deepTest/et:l_1_1/et:l_1_2", "https://test.com/element");
        assertEquals(List.of("name", "first-name"), childNames(l12));
        assertSame(global(xsd, "name", "https://test.com/element"), l12.getChildElements().getFirst());

        // the sequence in the choice
        XsdElementDeclaration child = global(xsd, "child", "https://test.com/element");
        assertEquals(List.of("name", "first-name", "middle-name", "last-name"), childNames(child));
        assertFalse(child.isRepeatable(name("first-name", "https://test.com/element")));

        assertTrue(global(xsd, "mixedContentTest", "https://test.com/element").isMixed());
        assertFalse(child.isMixed());
        assertEquals(new XmlExpandedName("string", XS), global(xsd, "name", "https://test.com/element")
            .getSimpleContentType().getName());
    }

    @Test
    public void circular() throws Exception {
        Xsd xsd = getXsd("circularTest.xsd");
        XsdElementDeclaration refCircleTest = global(xsd, "refCircleTest", "https://test.com/circular");
        assertEquals(List.of("refCircleTest", "circleEnd"), childNames(refCircleTest));
        assertSame(refCircleTest, refCircleTest.getChildElements().getFirst());

        // a local element of a recursive named type
        XsdElementDeclaration circle = path(xsd, "/ct:complexTypeCircleTest/ct:circle/ct:circle",
            "https://test.com/circular");
        assertSame(circle, circle.getChildElements().getFirst());
    }

    @Test
    public void restriction() throws Exception {
        Xsd xsd = getXsd("restrictionTest.xsd");
        XsdElementDeclaration restriction = global(xsd, "elementRestrictionTest", "https://test.com/restriction");
        assertEquals(List.of("element"), childNames(restriction));
        assertEquals("https://test.com/simpleElement", restriction.getChildElements().getFirst().getUri());
        assertTrue(restriction.isRepeatable(name("element", "https://test.com/simpleElement")));
    }

    @Test
    public void extension() throws Exception {
        Xsd xsd = getXsd("extensionTest.xsd");
        XsdElementDeclaration extension = global(xsd, "elementExtensionTest", "https://test.com/extension");
        // the content of the base type first
        assertEquals(List.of("element", "element2", "subExtension"), childNames(extension));
        assertEquals(new XmlExpandedName("int", XS),
            extension.getChildElements().get(1).getSimpleContentType().getName());

        XsdElementDeclaration subExtension = extension.getChildElements().get(2);
        assertEquals(List.of("element", "element3"), childNames(subExtension));
        assertFalse(subExtension.isRepeatable(name("element", "https://test.com/simpleElement")));
        assertTrue(subExtension.isRepeatable(name("element3", "https://test.com/extension")));
    }

    @Test
    public void includeCircle() throws Exception {
        Xsd xsd = getXsd("includeCircleTestA.xsd");
        XsdElementDeclaration includeA = global(xsd, "includeA", "");
        XsdElementDeclaration includeB = global(xsd, "includeB", "");
        assertEquals(List.of("includeB", "A"), childNames(includeA));
        assertEquals(List.of("includeA", "B"), childNames(includeB));
        assertSame(includeB, includeA.getChildElements().getFirst());
        assertSame(includeA, includeB.getChildElements().getFirst());
    }

    @Test
    public void includeReference() throws Exception {
        Xsd xsd = getXsd("includeReferenceTestA.xsd");
        assertEquals(List.of("structure"), childNames(global(xsd, "root", "")));
    }

    @Test
    public void redefine() throws Exception {
        Xsd xsd = getXsd("includeCircleRedefineTest.xsd");
        // the chameleon includes take the namespace of the redefining schema
        XsdElementDeclaration includeA = global(xsd, "includeA", "https://test.com/redefine");
        XsdElementDeclaration includeB = global(xsd, "includeB", "https://test.com/redefine");
        // restriction: the choice is no longer repeatable
        assertEquals(List.of("includeB", "A"), childNames(includeA));
        assertFalse(includeA.isRepeatable(name("A", "https://test.com/redefine")));
        // extension: C is appended
        assertEquals(List.of("includeA", "B", "C"), childNames(includeB));
        assertTrue(includeB.isRepeatable(name("C", "https://test.com/redefine")));
    }

    /**
     * B and C redefine each other, which Xerces rejects.
     */
    @Test
    public void circularRedefine() {
        assertThrows(XsdParseException.class, () -> getXsd("redefineA.xsd"));
    }

    /**
     * A schema document with a DOCTYPE, loaded through the catalog and as a resource: its relative DTD is resolved
     * against the schema document, and it is not a schema document itself.
     */
    @Test
    public void doctype() throws Exception {
        for (Xsd xsd : List.of(getXsd("doctypeTest.xsd"), XsdUtil.getXsdFromResource("xsd/test/doctypeTest.xsd"))) {
            assertNotNull(xsd.getGlobalElementDeclaration(name("doctypeTest", "https://test.com/doctype")));
            assertEquals(1, xsd.getDocumentMap().size());
        }
    }

    @Test
    public void attributes() throws Exception {
        Xsd xsd = getXsd("attributeTest.xsd");
        XsdElementDeclaration textElement = global(xsd, "textElement", "https://test.com/attribute");
        assertEquals(List.of("type", "text"), textElement.getAttributes().stream()
            .map(XsdAttributeDeclaration::getLocalName).toList());
        assertFalse(textElement.hasAnyAttribute());

        XsdElementDeclaration anyAttributeElement = global(xsd, "anyAttributeElement", "https://test.com/attribute");
        assertTrue(anyAttributeElement.getAttributes().isEmpty());
        assertTrue(anyAttributeElement.hasAnyAttribute());
    }

    @Test
    public void mods() throws Exception {
        Xsd xsd = getXsd("mods-3-8.xsd");
        String mods = "http://www.loc.gov/mods/v3";
        XsdElementDeclaration dateIssued = path(xsd, "/mods:mods/mods:originInfo/mods:dateIssued", mods);
        // a complex type with simple content: xs:string, extended by stringPlusLanguage and dateDefinition
        assertFalse(dateIssued.hasSimpleType());
        assertEquals(new XmlExpandedName("string", XS), dateIssued.getSimpleContentType().getName());
        assertNotNull(dateIssued.getAttribute(name("encoding", "")));
        assertNotNull(dateIssued.getAttribute(name("keyDate", "")));
        assertNotNull(dateIssued.getAttribute(name("lang", "")));
        assertNotNull(dateIssued.getAttribute(name("lang", "http://www.w3.org/XML/1998/namespace")));

        XsdElementDeclaration extension = path(xsd, "/mods:mods/mods:extension", mods);
        assertTrue(extension.hasAny());
        assertTrue(extension.isMixed());

        XsdElementDeclaration name = path(xsd, "/mods:mods/mods:name", mods);
        assertNotNull(name.getAttribute(name("href", "http://www.w3.org/1999/xlink")));
    }

    private static XsdElementDeclaration global(Xsd xsd, String localName, String uri) {
        XsdElementDeclaration declaration = xsd.getGlobalElementDeclaration(name(localName, uri));
        assertNotNull(declaration, "no global element " + localName);
        return declaration;
    }

    private static XsdElementDeclaration path(Xsd xsd, String path, String uri) throws Exception {
        String prefix = path.substring(1, path.indexOf(':'));
        return xsd.resolveDeclarationPath(XmlPath.of(path, Map.of(prefix, new XmlNamespace(prefix, uri))))
            .getLast();
    }

    private static List<String> childNames(XsdElementDeclaration declaration) {
        return declaration.getChildElements().stream().map(XsdElementDeclaration::getLocalName).toList();
    }

    private static XmlExpandedName name(String localName, String uri) {
        return new XmlExpandedName(localName, uri);
    }

}
