package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * An element declared twice in the content model of its parent, with the same type: json2xml chooses the declaration
 * like xml2json does, even if the json has no namespaces.
 */
public class Json2XmlRepeatedElementTest {

    @Test
    public void roundTripWithoutNamespaces() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        String xml = "<r:root xmlns:r=\"https://test.com/repeated\"><r:a>1</r:a><r:b>x</r:b><r:a>2</r:a></r:root>";
        Document document = new SAXBuilder().build(new StringReader(xml));
        SerializerSettings settings = new SerializerSettingsBuilder()
            .namespaceHandling(SerializerSettings.NamespaceDeclaration.OMIT)
            .build();

        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(document);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.getNamespace("r", "https://test.com/repeated")), List.of()));
        Element result = json2xml.serialize(json).getRootElement();
        assertEquals(xml, new XMLOutputter(Format.getRawFormat().setOmitDeclaration(true)).outputString(result));
    }

    /**
     * The same element declared twice with different types (the schema is invalid): json2xml can't choose a
     * declaration, like resolveChildDeclaration of the xsd.
     */
    @Test
    public void differentTypesAreAmbiguous() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        ObjectNode json = (ObjectNode) new ObjectMapper().readTree("""
            { "a": [ { "$": "1" } ] }""");
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(new XmlName("invalid", Namespace.getNamespace("r", "https://test.com/repeated")), List.of()));
        SerializationException exception = assertThrows(SerializationException.class, () -> json2xml.serialize(json));
        assertTrue(exception.getMessage().contains("ambiguous"), exception.getMessage());
    }

}
