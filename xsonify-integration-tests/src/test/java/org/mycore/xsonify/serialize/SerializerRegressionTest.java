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

import com.fasterxml.jackson.databind.ObjectMapper;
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

    /**
     * Children are grouped by name in json. If that changes their order, the parent gets the names of its children
     * in document order. The children themselves keep the json shape they have without order, e.g. plain strings.
     * The order of an unbounded xs:choice is significant (the subdivisions of mods:subject).
     */
    @Test
    public void choiceOrder() throws Exception {
        XmlDocument xml = parse("""
            <root>
              <subject>
                <topic>a</topic>
                <geographic>b</geographic>
                <topic>c</topic>
              </subject>
            </root>""");

        ObjectNode json = new Xml2JsonSerializer(xsd).serialize(xml);

        assertEquals("""
            {"$order":["topic","geographic","topic"],"topic":["a","c"],"geographic":["b"]}""",
            json.get("subject").toString());
        for (SerializerSettings.PlainTextHandling plainTextHandling : SerializerSettings.PlainTextHandling.values()) {
            SerializerSettings settings = new SerializerSettingsBuilder()
                .plainTextHandling(plainTextHandling)
                .build();
            assertRoundTrip(xml, settings);
        }
    }

    /**
     * No order is written if the grouping by name keeps the order of the children.
     */
    @Test
    public void noOrderIfGroupingKeepsOrder() throws Exception {
        XmlDocument xml = parse("""
            <root>
              <subject>
                <topic>a</topic>
                <topic>c</topic>
                <geographic>b</geographic>
              </subject>
            </root>""");

        ObjectNode json = new Xml2JsonSerializer(xsd).serialize(xml);

        assertEquals("""
            {"topic":["a","c"],"geographic":["b"]}""", json.get("subject").toString());
        assertRoundTrip(xml, new SerializerSettings());
    }

    /**
     * xsonify 1.1 wrote the position of each element in its parent. Such json is still read.
     */
    @Test
    public void indexOfXsonify11() throws Exception {
        String json = """
            {"subject":{
              "topic":[{"$":"a","$index":0},{"$":"c","$index":2}],
              "geographic":{"$":"b","$index":1}
            }}""";

        assertJson2Xml(json, "<root><subject><topic>a</topic><geographic>b</geographic><topic>c</topic></subject></root>");
    }

    /**
     * A client may edit the json without updating the order: names without a remaining element are skipped, and
     * elements missing in the order are appended.
     */
    @Test
    public void lenientOrder() throws Exception {
        String json = """
            {"subject":{
              "$order":["geographic","unknown","topic","geographic"],
              "topic":["a","c"],
              "geographic":"b",
              "temporal":"t"
            }}""";

        assertJson2Xml(json, "<root><subject><geographic>b</geographic><topic>a</topic><topic>c</topic>"
            + "<temporal>t</temporal></subject></root>");
    }

    /**
     * A local element declared twice with the same name and type in one content model is valid XSD. Resolving it
     * used to throw an XsdAmbiguousNodeException (issue #2). It is always an array, even with one occurrence.
     */
    @Test
    public void repeatedElementWithSameType() throws Exception {
        XmlDocument xml = parse("""
            <root>
              <range>
                <value>1</value>
                <unit>m</unit>
                <value>5</value>
              </range>
            </root>""");

        ObjectNode json = new Xml2JsonSerializer(xsd).serialize(xml);

        assertEquals("[1,5]", json.get("range").get("value").toString());
        assertRoundTrip(xml, new SerializerSettings());

        // the json shape doesn't depend on the number of occurrences
        XmlDocument single = parse("<root><range><value>1</value><unit>m</unit></range></root>");
        assertEquals("[1]", new Xml2JsonSerializer(xsd).serialize(single).get("range").get("value").toString());
    }

    private static void assertJson2Xml(String json, String expectedXml) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, new SerializerSettings());
        json2xml.setRootName(new XmlName("root", XmlNamespace.EMPTY));
        XmlDocument xml = json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));

        assertXmlEquals(parse(expectedXml), xml, json);
    }

    private static void assertRoundTrip(XmlDocument xml, SerializerSettings settings) throws Exception {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);

        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setRootName(new XmlName("root", XmlNamespace.EMPTY));
        XmlDocument roundTripped = json2xml.serialize(json);

        assertXmlEquals(xml, roundTripped, json.toPrettyString());
    }

    private static void assertXmlEquals(XmlDocument expected, XmlDocument actual, String json) {
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .setNormalizeText(true)
            .equalsWithResult(expected.getRoot(), actual.getRoot());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json
            + "\nxml: " + actual.toXml(true));
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
