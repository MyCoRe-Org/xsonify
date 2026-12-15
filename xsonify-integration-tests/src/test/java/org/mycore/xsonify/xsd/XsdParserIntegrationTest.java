package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jdom2.Namespace;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.xml.sax.InputSource;
import org.xml.sax.ext.DefaultHandler2;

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
            assertEquals(schemaLocation, xsd.getDocumentLocations().getFirst());
        }
    }

    @Test
    public void xml11PrefixUndeclarationIsNotCollected() throws Exception {
        String schema = """
            <?xml version="1.1"?>
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:p="">
              <xs:element name="root" type="xs:string"/>
            </xs:schema>""";
        XsdParser parser = new XsdParser((publicId, systemId) -> new InputSource(new StringReader(schema)));
        Xsd xsd = parser.parse("schema.xsd");

        assertNotNull(xsd.getGlobalElementDeclaration(name("root", "")));
        assertFalse(xsd.collectNamespaces().containsKey("p"));
        assertEquals(XS, xsd.collectNamespaces("xs").iterator().next().getURI());
    }

    @Test
    public void prefixesByNamespace() throws Exception {
        String schema = """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns="urn:a" xmlns:a="urn:a" xmlns:b="urn:a"
                       xmlns:c="urn:c" targetNamespace="urn:a">
              <xs:element name="root" type="xs:string"/>
            </xs:schema>""";
        XsdParser parser = new XsdParser((publicId, systemId) -> new InputSource(new StringReader(schema)));
        Xsd xsd = parser.parse("schema.xsd");

        // in the order of declaration, without the default namespace
        assertEquals(List.of("a", "b"), List.copyOf(xsd.getPrefixes("urn:a")));
        assertEquals(Set.of("c"), xsd.getPrefixes("urn:c"));
        assertEquals(Set.of("xs"), xsd.getPrefixes(XS));
        assertNull(xsd.getPrefixes("urn:unknown"));
    }

    @Test
    public void documentLocations() throws Exception {
        Xsd xsd = getXsd("test.xsd");
        // imports, includes and the documents they import or include in turn
        assertTrue(xsd.getDocumentLocations().containsAll(List.of("test.xsd", "elementTest.xsd",
            "circularTest.xsd", "includeCircleTestA.xsd", "includeCircleTestB.xsd", "sameNameTestA.xsd",
            "sameNameTestB.xsd", "simpleElement.xsd")));
        assertEquals("https://test.com/circular", xsd.collectNamespaces("ct").iterator().next().getURI());
    }

    @Test
    public void relativeIncludesUseTheirParentSchemaAsBase() throws Exception {
        String rootLocation = "file:///schemas/root.xsd";
        Map<String, String> documents = Map.of(
            "/schemas/root.xsd", """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  <xs:include schemaLocation="left/parent.xsd"/>
                  <xs:include schemaLocation="right/parent.xsd"/>
                  <xs:element name="left" type="LeftType"/>
                  <xs:element name="right" type="RightType"/>
                </xs:schema>
                """,
            "/schemas/left/parent.xsd", relativeInclude(),
            "/schemas/right/parent.xsd", relativeInclude(),
            "/schemas/left/child.xsd", childSchema("l", "urn:left", "LeftType"),
            "/schemas/right/child.xsd", childSchema("r", "urn:right", "RightType"));
        XsdParser parser = new XsdParser(new DefaultHandler2() {
            @Override
            public InputSource resolveEntity(String name, String publicId, String baseURI, String systemId) {
                URI location = baseURI == null ? URI.create(systemId) : URI.create(baseURI).resolve(systemId);
                String schema = documents.get(location.getPath());
                if (schema == null) {
                    return null;
                }
                InputSource source = new InputSource(new StringReader(schema));
                source.setSystemId(location.toString());
                return source;
            }
        });

        Xsd schema = parser.parse(rootLocation);

        assertNotNull(schema.getGlobalElementDeclaration(name("left", "")));
        assertNotNull(schema.getGlobalElementDeclaration(name("right", "")));
        assertEquals("urn:left", schema.collectNamespaces("l").iterator().next().getURI());
        assertEquals("urn:right", schema.collectNamespaces("r").iterator().next().getURI());
        assertEquals(List.of(rootLocation, "left/parent.xsd", "child.xsd", "right/parent.xsd"),
            schema.getDocumentLocations());
    }

    private static String relativeInclude() {
        return """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
              <xs:include schemaLocation="child.xsd"/>
            </xs:schema>
            """;
    }

    private static String childSchema(String prefix, String uri, String type) {
        return """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:%s="%s">
              <xs:simpleType name="%s"><xs:restriction base="xs:string"/></xs:simpleType>
            </xs:schema>
            """.formatted(prefix, uri, type);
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
            assertEquals(1, xsd.getDocumentLocations().size());
        }
    }

    @Test
    public void doctypeWithStreamOnlySchemaSource() throws Exception {
        URL location = getClass().getResource("/xsd/test/doctypeTest.xsd");
        XsdParser parser = new XsdParser((publicId, systemId) -> new InputSource(location.openStream()));

        Xsd schema = parser.parse(location.toExternalForm());

        assertNotNull(schema.getGlobalElementDeclaration(name("doctypeTest", "https://test.com/doctype")));
        assertEquals(1, schema.getDocumentLocations().size());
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

        // the unbounded choice of modsGroup: nothing is required
        XsdElementDeclaration modsRoot = global(xsd, "mods", mods);
        assertTrue(modsRoot.getChildElements().stream().noneMatch(child -> modsRoot.isRequired(child.getName())));
        assertEquals(new XmlExpandedName("modsDefinition", mods), modsRoot.getTypeName());
    }

    @Test
    public void mycoreobject() throws Exception {
        Xsd xsd = getXsd("datamodel-mods.xsd");
        XsdElementDeclaration mycoreobject = global(xsd, "mycoreobject", "");
        // xs:all
        assertTrue(mycoreobject.isRequired(name("metadata", "")));
        assertFalse(mycoreobject.isRequired(name("structure", "")));
        assertTrue(mycoreobject.getAttribute(name("ID", "")).isRequired());
        assertFalse(mycoreobject.getAttribute(name("label", "")).isRequired());

        XsdElementDeclaration modsContainer = xsd.resolveDeclarationPath(
            XmlPath.of("/mycoreobject/metadata/def.modsContainer")).getLast();
        assertTrue(modsContainer.isRequired(name("modsContainer", "")));
        XsdAttributeDeclaration modsClass = modsContainer.getAttribute(name("class", ""));
        assertTrue(modsClass.isRequired());
        assertEquals("MCRMetaXML", modsClass.getFixedValue());
        assertFalse(modsContainer.getAttribute(name("heritable", "")).isRequired());
    }

    private static XsdElementDeclaration global(Xsd xsd, String localName, String uri) {
        XsdElementDeclaration declaration = xsd.getGlobalElementDeclaration(name(localName, uri));
        assertNotNull(declaration, "no global element " + localName);
        return declaration;
    }

    private static XsdElementDeclaration path(Xsd xsd, String path, String uri) throws Exception {
        String prefix = path.substring(1, path.indexOf(':'));
        return xsd.resolveDeclarationPath(XmlPath.of(path, Map.of(prefix, Namespace.getNamespace(prefix, uri))))
            .getLast();
    }

    private static List<String> childNames(XsdElementDeclaration declaration) {
        return declaration.getChildElements().stream().map(XsdElementDeclaration::getLocalName).toList();
    }

    private static XmlExpandedName name(String localName, String uri) {
        return new XmlExpandedName(localName, uri);
    }

}
