package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Attributes in a namespace whose prefix the json omits, because there is no prefix conflict: json2xml has to put
 * them in their namespace again, with a prefix.
 */
public class QualifiedAttributeTest {

    private static final String URI = "https://test.com/qualified";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromCatalog("qualifiedAttributeTest.xsd");
    }

    /**
     * A global attribute in the namespace of the element, xml:lang and a local attribute qualified by form.
     */
    @Test
    public void qualifiedAttributes() throws Exception {
        assertRoundTrip("""
            <q:root xmlns:q="https://test.com/qualified">
              <q:element q:global="g" xml:lang="de" local="l" q:form="f"/>
            </q:root>""", Namespace.getNamespace("q", URI));
    }

    /**
     * The same with a default namespace: the attributes need a prefix nevertheless.
     */
    @Test
    public void qualifiedAttributesDefaultNamespace() throws Exception {
        assertRoundTrip("""
            <root xmlns="https://test.com/qualified" xmlns:q="https://test.com/qualified">
              <element q:global="g" xml:lang="de" local="l" q:form="f"/>
            </root>""", Namespace.getNamespace("", URI));
    }

    /**
     * A qualified and an unqualified attribute with the same local name: xml2json keeps the prefix of the qualified
     * one, so both survive.
     */
    @Test
    public void sameLocalName() throws Exception {
        assertRoundTrip("""
            <q:root xmlns:q="https://test.com/qualified">
              <q:element/>
              <q:fixedElement q:type="fixedValue" type="y"/>
            </q:root>""", Namespace.getNamespace("q", URI));
    }

    /**
     * The json keeps the prefix of a qualified attribute because of a name conflict, but the document uses another
     * prefix than the schema: the json has the schema's prefix, which json2xml resolves without a namespace declaration
     * in the json.
     */
    @Test
    public void schemaPrefixInsteadOfDocumentPrefix() throws Exception {
        Document xml = parse("""
            <root xmlns="https://test.com/qualified">
              <element/>
              <fixedElement xmlns:attns0="https://test.com/qualified" attns0:type="fixedValue" type="y"/>
            </root>""");
        String json = new Xml2JsonSerializer(xsd).serialize(xml).toString();
        assertTrue(json.contains("\"@q:type\""), json);
        assertFalse(json.contains("attns0"), json);

        // the same attributes, with the schema's prefix
        Element fixedElement = toXml(json, Namespace.getNamespace("", URI)).getRootElement()
            .getChild("fixedElement", Namespace.getNamespace(URI));
        assertEquals("fixedValue", fixedElement.getAttributeValue("type", Namespace.getNamespace(URI)));
        assertEquals("y", fixedElement.getAttributeValue("type"));
    }

    /**
     * The same, but the document binds the schema's prefix to another namespace: the json keeps the document's prefix.
     */
    @Test
    public void documentPrefixIfSchemaPrefixIsBound() throws Exception {
        String json = new Xml2JsonSerializer(xsd).serialize(parse("""
            <root xmlns="https://test.com/qualified" xmlns:q="https://test.com/other">
              <element/>
              <fixedElement xmlns:attns0="https://test.com/qualified" attns0:type="fixedValue" type="y"/>
            </root>""")).toString();
        assertTrue(json.contains("\"@attns0:type\""), json);
        assertFalse(json.contains("\"@q:type\""), json);
    }

    /**
     * A fixed attribute omitted in the json is added again in its namespace, even if the json declares no prefix for
     * it, and not as the local attribute with the same local name.
     */
    @Test
    public void fixedAttribute() throws Exception {
        SerializerSettings settings = new SerializerSettingsBuilder()
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)
            .namespaceHandling(NamespaceDeclaration.OMIT)
            .build();
        Document xml = parse("""
            <root xmlns="https://test.com/qualified">
              <element/>
              <fixedElement/>
            </root>""");
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.getNamespace("", URI)), List.of()));

        Element fixedElement = json2xml.serialize(json).getRootElement().getChildren().get(1);
        assertEquals("fixedValue", fixedElement.getAttributeValue("type", Namespace.getNamespace(URI)));
        assertNull(fixedElement.getAttributeValue("type"));
    }

    /**
     * The same next to a value of the local attribute: both survive the round trip.
     */
    @Test
    public void fixedAttributeNextToLocal() throws Exception {
        SerializerSettings settings = new SerializerSettingsBuilder()
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)
            .build();
        Document xml = parse("""
            <q:root xmlns:q="https://test.com/qualified">
              <q:fixedElement q:type="fixedValue" type="t"/>
            </q:root>""");
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.getNamespace("q", URI)), List.of()));

        Element fixedElement = json2xml.serialize(json).getRootElement().getChildren().getFirst();
        assertEquals("fixedValue", fixedElement.getAttributeValue("type", Namespace.getNamespace(URI)), json::toPrettyString);
        assertEquals("t", fixedElement.getAttributeValue("type"), json::toPrettyString);
    }

    /**
     * An attribute name without prefix which matches a qualified and an unqualified attribute is the unqualified one.
     */
    @Test
    public void unprefixedNameOfTwoAttributes() throws Exception {
        Element fixedElement = toXml("""
            { "fixedElement": { "@type": "x" } }""", Namespace.getNamespace("q", URI)).getRootElement().getChildren().getFirst();
        assertEquals("x", fixedElement.getAttributeValue("type"));
        assertNull(fixedElement.getAttributeValue("type", Namespace.getNamespace(URI)));
    }

    /**
     * The prefix the schema uses for the namespace of an attribute is bound to another namespace in the json: a
     * prefix is generated.
     */
    @Test
    public void generatedPrefix() throws Exception {
        Document xml = toXml("""
            { "@xmlns:q": "https://test.com/other", "element": [ { "@global": "g" } ] }""",
            Namespace.getNamespace("", URI));
        Element element = xml.getRootElement().getChildren().getFirst();
        assertEquals("g", element.getAttributeValue("global", Namespace.getNamespace(URI)));
        assertEquals("https://test.com/other", element.getNamespace("q").getURI());
        assertEquals(URI, element.getNamespace("ns0").getURI());
    }

    /**
     * The attribute declarations have the namespace the attributes have in a document: an attribute reference the one
     * of the declaration it refers to, a local attribute none unless it is qualified by form.
     */
    @Test
    public void attributeNamespaces() {
        XsdElementDeclaration element = xsd.getGlobalElementDeclaration(new XmlExpandedName("element", URI));
        assertNotNull(element.getAttribute(new XmlExpandedName("global", URI)));
        assertNotNull(element.getAttribute(new XmlExpandedName("local", "")));
        assertNotNull(element.getAttribute(new XmlExpandedName("form", URI)));
        assertNull(element.getAttribute(new XmlExpandedName("local", URI)));
    }

    private static Document toXml(String json, Namespace rootNamespace) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", rootNamespace), List.of()));
        return json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));
    }

    private static void assertRoundTrip(String xmlString, Namespace rootNamespace) throws Exception {
        Document xml = parse(xmlString);
        SerializerSettings settings = new SerializerSettings();
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);

        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", rootNamespace), List.of()));
        Document roundTripped = json2xml.serialize(json);

        // where the prefixes are declared doesn't matter
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .setNormalizeText(true)
            .setIgnoreAdditionalNamespaces(true)
            .equalsWithResult(xml.getRootElement(), roundTripped.getRootElement());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json.toPrettyString()
            + "\nxml: " + new XMLOutputter(Format.getPrettyFormat()).outputString(roundTripped));
    }

    private static Document parse(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml));
    }

}
