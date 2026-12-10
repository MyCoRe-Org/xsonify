package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A prefixed attribute in json whose prefix is neither declared in the json nor given to the serializer: json2xml
 * takes the namespace from the schema.
 */
public class Json2XmlAttributeNamespaceTest {

    private static final Namespace MODS = Namespace.getNamespace("mods", "http://www.loc.gov/mods/v3");

    private static final Namespace TEST = Namespace.getNamespace("", "https://test.com/v1");

    /**
     * The attribute is declared by the element: its declaration has the namespace.
     */
    @Test
    public void declaredAttribute() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("mods-3-8.xsd");
        Document xml = toXml(xsd, new XmlName("mods", MODS), List.of(MODS), """
            { "name": { "@type": "personal", "@xlink:href": "https://example.org/p/1", "namePart": "N" } }""");

        Element name = xml.getRootElement().getChildren().getFirst();
        assertEquals("personal", name.getAttributeValue("type"));
        assertEquals("https://example.org/p/1", name.getAttributeValue("href", Namespace.getNamespace("http://www.w3.org/1999/xlink")));
    }

    /**
     * The attribute is only allowed by xs:anyAttribute: the prefix is resolved as the schema documents declare it.
     */
    @Test
    public void anyAttribute() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("test.xsd");
        Document xml = toXml(xsd, new XmlName("root", TEST), List.of(TEST), """
            { "at:attributeTest": { "at:anyAttributeElement": { "@at:globalAttribute": "value" } } }""");

        Element element = xml.getRootElement().getChildren().getFirst().getChildren().getFirst();
        assertEquals("value", element.getAttributeValue("globalAttribute", Namespace.getNamespace("https://test.com/attribute")));
    }

    /**
     * The element is content of xs:any, so it has no declaration: the prefix is resolved as the schema documents
     * declare it.
     */
    @Test
    public void anyContent() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromCatalog("test.xsd");
        Document xml = toXml(xsd, new XmlName("root", TEST), List.of(TEST), """
            { "anyTest": { "custom": { "@at:globalAttribute": "value" } } }""");

        Element element = xml.getRootElement().getChildren().getFirst().getChildren().getFirst();
        assertEquals("value", element.getAttributeValue("globalAttribute", Namespace.getNamespace("https://test.com/attribute")));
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

    private static Document toXml(Xsd xsd, XmlName rootName, List<Namespace> namespaces, String json)
        throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(rootName, namespaces));
        return json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));
    }

}
