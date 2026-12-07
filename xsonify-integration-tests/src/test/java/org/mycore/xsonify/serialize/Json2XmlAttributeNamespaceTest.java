package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlElement;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A prefixed attribute in json whose prefix is neither declared in the json nor given to the serializer: json2xml
 * takes the namespace from the schema.
 */
public class Json2XmlAttributeNamespaceTest {

    private static final XmlNamespace MODS = new XmlNamespace("mods", "http://www.loc.gov/mods/v3");

    private static final XmlNamespace TEST = new XmlNamespace("", "https://test.com/v1");

    /**
     * The attribute is declared by the element: its declaration has the namespace.
     */
    @Test
    public void declaredAttribute() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("mods-3-8.xsd");
        XmlDocument xml = toXml(xsd, new XmlName("mods", MODS), List.of(MODS), """
            { "name": { "@type": "personal", "@xlink:href": "https://example.org/p/1", "namePart": "N" } }""");

        XmlElement name = xml.getRoot().getElements().getFirst();
        assertEquals("personal", name.getAttribute("type", ""));
        assertEquals("https://example.org/p/1", name.getAttribute("href", "http://www.w3.org/1999/xlink"));
    }

    /**
     * The attribute is only allowed by xs:anyAttribute: the prefix is resolved as the schema documents declare it.
     */
    @Test
    public void anyAttribute() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("test.xsd");
        XmlDocument xml = toXml(xsd, new XmlName("root", TEST), List.of(TEST), """
            { "at:attributeTest": { "at:anyAttributeElement": { "@at:globalAttribute": "value" } } }""");

        XmlElement element = xml.getRoot().getElements().getFirst().getElements().getFirst();
        assertEquals("value", element.getAttribute("globalAttribute", "https://test.com/attribute"));
    }

    /**
     * The element is content of xs:any, so it has no declaration: the prefix is resolved as the schema documents
     * declare it.
     */
    @Test
    public void anyContent() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("test.xsd");
        XmlDocument xml = toXml(xsd, new XmlName("root", TEST), List.of(TEST), """
            { "anyTest": { "custom": { "@at:globalAttribute": "value" } } }""");

        XmlElement element = xml.getRoot().getElements().getFirst().getElements().getFirst();
        assertEquals("value", element.getAttribute("globalAttribute", "https://test.com/attribute"));
    }

    /**
     * A prefix neither json, serializer nor schema know can't be resolved.
     */
    @Test
    public void unknownPrefix() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("test.xsd");
        assertThrows(SerializationException.class, () -> toXml(xsd, new XmlName("root", TEST), List.of(TEST), """
            { "at:attributeTest": { "at:anyAttributeElement": { "@unknown:attribute": "value" } } }"""));
    }

    /**
     * The local name of a declared attribute doesn't bind an unknown prefix to the namespace of the declaration.
     */
    @Test
    public void unknownPrefixOfDeclaredAttribute() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("mods-3-8.xsd");
        assertThrows(SerializationException.class, () -> toXml(xsd, new XmlName("mods", MODS), List.of(MODS), """
            { "name": { "@type": "personal", "@foo:href": "https://example.org/p/1", "namePart": "N" } }"""));
    }

    private static XmlDocument toXml(Xsd xsd, XmlName rootName, List<XmlNamespace> namespaces, String json)
        throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, new SerializerSettings());
        json2xml.setRootName(rootName);
        json2xml.setNamespaces(namespaces);
        return json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));
    }

}
