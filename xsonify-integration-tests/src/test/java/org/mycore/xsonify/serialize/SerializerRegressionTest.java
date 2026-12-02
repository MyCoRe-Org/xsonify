package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlSaxParser;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Regression tests for serializer bugs found outside the round-trip test data.
 */
public class SerializerRegressionTest {

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("xsd/test/serializerRegressionTest.xsd");
    }

    /**
     * xs:boolean allows 'true', 'false', '1' and '0'. '1' used to be serialized as false.
     */
    @Test
    public void booleanLexicalForms() throws Exception {
        XmlDocument xml = parse("""
            <root enabled="1">
              <flag>1</flag>
              <flag>0</flag>
              <flag>true</flag>
              <flag> false </flag>
            </root>""");

        ObjectNode json = new Xml2JsonSerializer(xsd).serialize(xml);

        assertEquals("[true,false,true,false]", json.get("flag").toString());
        assertTrue(json.get("@enabled").isBoolean());
        assertTrue(json.get("@enabled").booleanValue());
    }

    /**
     * xs:double allows INF, -INF and NaN, which have no JSON number representation. They used to throw a
     * NumberFormatException; now they are kept as strings and survive the round trip.
     */
    @Test
    public void specialDoubleValues() throws Exception {
        XmlDocument xml = parse("""
            <root factor="NaN">
              <double>INF</double>
              <double>-INF</double>
              <double>1.5</double>
            </root>""");

        ObjectNode json = new Xml2JsonSerializer(xsd).serialize(xml);

        assertEquals("[\"INF\",\"-INF\",1.5]", json.get("double").toString());
        assertEquals("NaN", json.get("@factor").textValue());
        assertRoundTrip(xml, new SerializerSettings());
    }

    /**
     * Elements inside a non-mixed xs:any container have no xsd definition. Serializing them used to throw a
     * NullPointerException.
     */
    @Test
    public void xsAnyElementChildren() throws Exception {
        XmlDocument xml = parse("""
            <root>
              <extension>
                <foo>bar</foo>
                <baz a="1">qux<deep>text</deep></baz>
                <foo>second</foo>
              </extension>
            </root>""");

        // xs:any content without namespace needs no namespace declaration in json (same json as in 1.1)
        String json = new Xml2JsonSerializer(xsd).serialize(xml).toString();
        assertFalse(json.contains("@xmlns"), json);

        for (SerializerSettings.PlainTextHandling plainTextHandling : SerializerSettings.PlainTextHandling.values()) {
            SerializerSettings settings = new SerializerSettingsBuilder()
                .plainTextHandling(plainTextHandling)
                .build();
            assertRoundTrip(xml, settings);
        }
    }

    private static void assertRoundTrip(XmlDocument xml, SerializerSettings settings) throws Exception {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);

        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", XmlNamespace.EMPTY));
        XmlDocument roundTripped = json2xml.serialize(json);

        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .setIgnoreOrder(true)
            .setNormalizeText(true)
            .equalsWithResult(xml.getRoot(), roundTripped.getRoot());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json.toPrettyString()
            + "\nxml: " + roundTripped.toXml(true));
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
