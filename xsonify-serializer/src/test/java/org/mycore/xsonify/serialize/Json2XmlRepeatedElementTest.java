package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlSaxParser;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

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
        XmlDocument document = new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        SerializerSettings settings = new SerializerSettingsBuilder()
            .namespaceHandling(SerializerSettings.NamespaceDeclaration.OMIT)
            .build();

        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(document);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", new XmlNamespace("r", "https://test.com/repeated")));
        assertEquals(xml, json2xml.serialize(json).toXml(false));
    }

}
