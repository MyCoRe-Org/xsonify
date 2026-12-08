package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlElement;
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlSaxParser;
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
            </q:root>""", new XmlNamespace("q", URI));
    }

    /**
     * The same with a default namespace: the attributes need a prefix nevertheless.
     */
    @Test
    public void qualifiedAttributesDefaultNamespace() throws Exception {
        assertRoundTrip("""
            <root xmlns="https://test.com/qualified" xmlns:q="https://test.com/qualified">
              <element q:global="g" xml:lang="de" local="l" q:form="f"/>
            </root>""", new XmlNamespace("", URI));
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
            </q:root>""", new XmlNamespace("q", URI));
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
        XmlDocument xml = parse("""
            <root xmlns="https://test.com/qualified">
              <element/>
              <fixedElement/>
            </root>""");
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", new XmlNamespace("", URI)));

        XmlElement fixedElement = json2xml.serialize(json).getRoot().getElements().get(1);
        assertEquals("fixedValue", fixedElement.getAttribute("type", URI));
        assertNull(fixedElement.getAttribute("type", ""));
    }

    /**
     * The same next to a value of the local attribute: both survive the round trip.
     */
    @Test
    public void fixedAttributeNextToLocal() throws Exception {
        SerializerSettings settings = new SerializerSettingsBuilder()
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)
            .build();
        XmlDocument xml = parse("""
            <q:root xmlns:q="https://test.com/qualified">
              <q:fixedElement q:type="fixedValue" type="t"/>
            </q:root>""");
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", new XmlNamespace("q", URI)));

        XmlElement fixedElement = json2xml.serialize(json).getRoot().getElements().getFirst();
        assertEquals("fixedValue", fixedElement.getAttribute("type", URI), json::toPrettyString);
        assertEquals("t", fixedElement.getAttribute("type", ""), json::toPrettyString);
    }

    /**
     * An attribute name without prefix which matches a qualified and an unqualified attribute is the unqualified one.
     */
    @Test
    public void unprefixedNameOfTwoAttributes() throws Exception {
        XmlElement fixedElement = toXml("""
            { "fixedElement": { "@type": "x" } }""", new XmlNamespace("q", URI)).getRoot().getElements().getFirst();
        assertEquals("x", fixedElement.getAttribute("type", ""));
        assertNull(fixedElement.getAttribute("type", URI));
    }

    /**
     * The prefix the schema uses for the namespace of an attribute is bound to another namespace in the json: a
     * prefix is generated.
     */
    @Test
    public void generatedPrefix() throws Exception {
        XmlDocument xml = toXml("""
            { "@xmlns:q": "https://test.com/other", "element": [ { "@global": "g" } ] }""",
            new XmlNamespace("", URI));
        XmlElement element = xml.getRoot().getElements().getFirst();
        assertEquals("g", element.getAttribute("global", URI));
        assertEquals("https://test.com/other", element.getNamespace("q").uri());
        assertEquals(URI, element.getNamespace("ns0").uri());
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

    private static XmlDocument toXml(String json, XmlNamespace rootNamespace) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, new SerializerSettings());
        json2xml.setRootName(new XmlName("root", rootNamespace));
        return json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));
    }

    private static void assertRoundTrip(String xmlString, XmlNamespace rootNamespace) throws Exception {
        XmlDocument xml = parse(xmlString);
        SerializerSettings settings = new SerializerSettings();
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);

        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", rootNamespace));
        XmlDocument roundTripped = json2xml.serialize(json);

        // where the prefixes are declared doesn't matter
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .setNormalizeText(true)
            .setIgnoreAdditionalNamespaces(true)
            .equalsWithResult(xml.getRoot(), roundTripped.getRoot());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json.toPrettyString()
            + "\nxml: " + roundTripped.toXml(true));
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
