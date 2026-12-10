package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.LineSeparator;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlName;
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
        Document xml = parse("""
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
        Document xml = parse("""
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
        Document xml = parse("""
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

    @Test
    public void xsAnyPreservesDefaultNamespaceResetOnPrefixedElement() throws Exception {
        Xsd schema = XsdUtil.getXsdFromCatalog("test.xsd");
        Document xml = parse("""
            <anyTest xmlns="https://test.com/v1">
              <p:box xmlns:p="urn:box" xmlns=""><item/></p:box>
            </anyTest>""");
        ObjectNode json = new Xml2JsonSerializer(schema).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema,
            Json2XmlSerializer.Options.withRootName(
                new XmlName("anyTest", Namespace.getNamespace("https://test.com/v1")), List.of()));

        Element box = serializer.serialize(json).getRootElement().getChildren().getFirst();
        assertEquals("", box.getChildren().getFirst().getNamespaceURI());
        assertTrue(box.getAdditionalNamespaces().contains(Namespace.NO_NAMESPACE));
    }

    @Test
    public void namespaceRelocationPreservesAliases() throws Exception {
        ObjectNode json = (ObjectNode) new ObjectMapper().readTree("""
            {"extension":{
              "left":{"@xmlns:p":"urn:x","@xmlns:q":"urn:x","@ref":"p:thing"},
              "q:right":{"@xmlns:r":"urn:x","@xmlns:q":"urn:x","@ref":"r:thing"}
            }}""");
        Json2XmlSerializer serializer = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.NO_NAMESPACE), List.of()));

        Element extension = serializer.serialize(json).getRootElement().getChild("extension");
        Element left = extension.getChildren().getFirst();
        Element right = extension.getChildren().getLast();

        assertEquals(Namespace.getNamespace("p", "urn:x"), left.getNamespace("p"));
        assertEquals(Namespace.getNamespace("r", "urn:x"), right.getNamespace("r"));
        assertEquals(Namespace.getNamespace("q", "urn:x"), extension.getNamespace("q"));
        assertEquals(List.of("p"), left.getAdditionalNamespaces().stream().map(Namespace::getPrefix).toList());
    }

    @Test
    public void unqualifiedAttributePreservesInheritedDefaultNamespace() throws Exception {
        Xsd schema = XsdUtil.getXsdFromResource("xsd/test/inheritedDefaultNamespaceTest.xsd");
        Document xml = parse("""
            <root xmlns="urn:doc">
              <p:parent xmlns:p="urn:doc" id="1"><item>hello</item></p:parent>
            </root>""");
        SerializerSettings settings = new SerializerSettingsBuilder()
            .elementPrefixHandling(SerializerSettings.PrefixHandling.RETAIN_ORIGINAL)
            .build();
        ObjectNode json = new Xml2JsonSerializer(schema, settings).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.getNamespace("urn:doc")), List.of()));

        Document roundTripped = serializer.serialize(json);
        Element child = roundTripped.getRootElement().getChildren().getFirst().getChildren().getFirst();
        assertEquals("urn:doc", child.getNamespaceURI());
    }

    @Test
    public void encodedMixedContentPreservesDefaultNamespaceOnPrefixedElement() throws Exception {
        Xsd schema = XsdUtil.getXsdFromResource("xsd/test/mixedContentNamespaceTest.xsd");
        Document xml = parse("""
            <r:root xmlns:r="urn:root" xmlns="urn:x">
              <r:outer xmlns:p="urn:x">
                <p:inner xmlns="urn:other">before<child/>after</p:inner>
              </r:outer>
            </r:root>""");
        SerializerSettings settings = new SerializerSettingsBuilder()
            .namespaceHandling(SerializerSettings.NamespaceDeclaration.ADD)
            .mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .build();
        ObjectNode json = new Xml2JsonSerializer(schema, settings).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema, settings,
            Json2XmlSerializer.Options.withRootName(XmlName.of(xml.getRootElement()), List.of()));

        Element outer = serializer.serialize(json).getRootElement().getChildren().getFirst();
        Element inner = outer.getChildren().getFirst();
        assertEquals("urn:other", inner.getChildren().getFirst().getNamespaceURI());
        assertEquals("p:inner", inner.getQualifiedName());
    }

    @Test
    public void encodedMixedContentPreservesInheritedPrefix() throws Exception {
        Xsd schema = XsdUtil.getXsdFromResource("xsd/test/mixedContentNamespaceTest.xsd");
        Document xml = parse("""
            <root xmlns="urn:root" xmlns:p="urn:x" xmlns:other="urn:other" xmlns:q="urn:qname">
              <outer>
                <p:inner>before<other:child ref="q:name"><other:local xmlns:other="urn:local"/></other:child>after</p:inner>
              </outer>
            </root>""");
        SerializerSettings settings = new SerializerSettingsBuilder()
            .mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .build();
        ObjectNode json = new Xml2JsonSerializer(schema, settings).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema, settings,
            Json2XmlSerializer.Options.withRootName(XmlName.of(xml.getRootElement()), List.of()));

        Element outer = serializer.serialize(json).getRootElement().getChildren().getFirst();
        Element child = outer.getChildren().getFirst().getChildren().getFirst();
        assertEquals("urn:other", child.getNamespaceURI());
        assertEquals("urn:qname", child.getNamespace("q").getURI());
        assertEquals("urn:local", child.getChildren().getFirst().getNamespaceURI());
    }

    @Test
    public void encodedMixedContentPreservesEmptyDefaultNamespace() throws Exception {
        Xsd schema = XsdUtil.getXsdFromResource("xsd/test/mixedContentNamespaceTest.xsd");
        Document xml = parse("""
            <r:root xmlns:r="urn:root" xmlns:p="urn:x">
              <r:outer><p:inner>before<child/>after</p:inner></r:outer>
            </r:root>""");
        SerializerSettings settings = new SerializerSettingsBuilder()
            .mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .build();
        ObjectNode json = new Xml2JsonSerializer(schema, settings).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.getNamespace("urn:root")), List.of()));

        Element outer = serializer.serialize(json).getRootElement().getChildren().getFirst();
        Element child = outer.getChildren().getFirst().getChildren().getFirst();
        assertEquals("", child.getNamespaceURI());
    }

    @Test
    public void encodedMixedContentLeavesUnusedInheritedPrefixOutOfFragment() throws Exception {
        Xsd schema = XsdUtil.getXsdFromResource("xsd/test/mixedContentNamespaceTest.xsd");
        Document xml = parse("""
            <root xmlns="urn:root" xmlns:p="urn:x" xmlns:q="urn:unused">
              <outer>
                <p:inner>before<child><q:local xmlns:q="urn:local" ref="q:value"/></child>after</p:inner>
              </outer>
            </root>""");
        SerializerSettings settings = new SerializerSettingsBuilder()
            .mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .additionalNamespaceDeclarationStrategy(SerializerSettings.AdditionalNamespaceDeclarationStrategy.MOVE_TO_ROOT)
            .build();
        ObjectNode json = new Xml2JsonSerializer(schema, settings).serialize(xml);
        Json2XmlSerializer serializer = new Json2XmlSerializer(schema, settings,
            Json2XmlSerializer.Options.withRootName(XmlName.of(xml.getRootElement()), List.of()));

        Element root = serializer.serialize(json).getRootElement();
        assertEquals("urn:local", root.getNamespace("q").getURI());
    }

    /**
     * Children are grouped by name in json. If that changes their order, the parent gets the names of its children
     * in document order. The children themselves keep the json shape they have without order, e.g. plain strings.
     * The order of an unbounded xs:choice is significant (the subdivisions of mods:subject).
     */
    @Test
    public void choiceOrder() throws Exception {
        Document xml = parse("""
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
        Document xml = parse("""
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
        Document xml = parse("""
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
        Document single = parse("<root><range><value>1</value><unit>m</unit></range></root>");
        assertEquals("[1]", new Xml2JsonSerializer(xsd).serialize(single).get("range").get("value").toString());
    }

    private static void assertJson2Xml(String json, String expectedXml) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.NO_NAMESPACE), List.of()));
        Document xml = json2xml.serialize((ObjectNode) new ObjectMapper().readTree(json));

        assertXmlEquals(parse(expectedXml), xml, json);
    }

    /**
     * json2xml used to write text and attribute values without escaping, so '&amp;' or '&lt;' gave XML which isn't
     * well-formed, and it always normalized the text, even with normalizeText=false.
     */
    @Test
    public void writtenXmlIsEscapedAndKeepsText() throws Exception {
        Document xml = parse("""
            <root>
              <subject>
                <topic>  Science &amp; Technology:  &lt;tags&gt;
                  over two lines </topic>
                <geographic>Thüringen "Grünes Herz"</geographic>
              </subject>
              <extension>
                <link href="https://example.org/?a=1&amp;b=&quot;2&quot;">Die </link>
              </extension>
            </root>""");
        SerializerSettings settings = new SerializerSettings(
            SerializerSettings.DEFAULT_OMIT_ROOT_ELEMENT,
            SerializerSettings.DEFAULT_NAMESPACE_HANDLING,
            false,
            SerializerSettings.DEFAULT_ELEMENT_PREFIX_HANDLING,
            SerializerSettings.DEFAULT_ATTRIBUTE_PREFIX_HANDLING,
            SerializerSettings.DEFAULT_JSON_STRUCTURE,
            SerializerSettings.DEFAULT_PLAIN_TEXT_HANDLING,
            SerializerSettings.DEFAULT_MIXED_CONTENT_HANDLING,
            SerializerSettings.DEFAULT_ADDITIONAL_NAMESPACE_DECLARATION_STRATEGY,
            SerializerSettings.DEFAULT_XS_ANY_NAMESPACE_STRATEGY,
            SerializerSettings.DEFAULT_FIXED_ATTRIBUTE_HANDLING);

        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.NO_NAMESPACE), List.of()));
        String written = new XMLOutputter(Format.getRawFormat().setLineSeparator(LineSeparator.NONE))
            .outputString(json2xml.serialize(json));

        // parsing the written xml again must work and give the original document, whitespace included
        Document reparsed = parse(written);
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .equalsWithResult(xml.getRootElement(), reparsed.getRootElement());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json.toPrettyString()
            + "\nxml: " + written);
        // the equality checker trims text, so check the whitespace explicitly
        Element topic = reparsed.getRootElement().getChildren().get(0).getChildren().get(0);
        assertEquals("  Science & Technology:  <tags>\n      over two lines ", textOf(topic));
        Element link = reparsed.getRootElement().getChildren().get(1).getChildren().get(0);
        assertEquals("Die ", textOf(link));
    }

    private static String textOf(Element element) {
        return element.getText();
    }

    private static void assertRoundTrip(Document xml, SerializerSettings settings) throws Exception {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);

        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", Namespace.NO_NAMESPACE), List.of()));
        Document roundTripped = json2xml.serialize(json);

        assertXmlEquals(xml, roundTripped, json.toPrettyString());
    }

    private static void assertXmlEquals(Document expected, Document actual, String json) {
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .setNormalizeText(true)
            .equalsWithResult(expected.getRootElement(), actual.getRootElement());
        assertTrue(result.isEqual(), () -> result.getDifference() + "\njson: " + json
            + "\nxml: " + new XMLOutputter(Format.getPrettyFormat()).outputString(actual));
    }

    private static Document parse(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml));
    }

}
