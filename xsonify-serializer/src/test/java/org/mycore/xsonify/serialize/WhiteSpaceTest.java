package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.LineSeparator;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.EmptyValueHandling;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

/**
 * xml2json writes a value as XML Schema sees it: its whitespace normalized by the {@code xs:whiteSpace} facet of its
 * type. Whitespace which is content (a {@code xs:string}, mixed content, content of {@code xs:any}) is kept.
 */
public class WhiteSpaceTest {

    private static final String NS = "https://test.com/whitespace";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("whiteSpaceTest.xsd");
    }

    @Test
    public void valuesAreNormalizedByTheirType() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" code=\" doi \" note=\" a  b \" xml:lang=\" de \">"
            + "<string>  a\n  b  </string><padded>a   </padded><normalized>a\tb\nc </normalized>"
            + "<token>  a  b  </token><code>\n  urn\n</code><union> doi </union><union> x  y </union>"
            + "<number> 42 </number></values>";
        ObjectNode json = xml2json(new SerializerSettings(), xml);

        // collapse: xs:token and its restrictions, xs:language, xs:int; replace: xs:normalizedString;
        // preserve: xs:string, also as member of a union
        assertEquals("{\"@code\":\"doi\",\"@note\":\" a  b \",\"@lang\":\"de\",\"string\":\"  a\\n  b  \","
            + "\"padded\":\"a   \",\"normalized\":\"a b c \",\"token\":\"a b\",\"code\":\"urn\","
            + "\"union\":[\"doi\",\" x  y \"],\"number\":42}", json.toString());
        // the enumerations and length facets match the values
        assertValid(new SerializerSettings(), json);
        assertEquals("<values xmlns=\"" + NS + "\" code=\"doi\" note=\" a  b \" xml:lang=\"de\">"
            + "<string>  a\n  b  </string><padded>a   </padded><normalized>a b c </normalized>"
            + "<token>a b</token><code>urn</code><union>doi</union><union> x  y </union>"
            + "<number>42</number></values>", json2xml(new SerializerSettings(), json));
    }

    @Test
    public void whitespaceOnlyTexts() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\">\n  <string>   </string>\n  <token>  </token>\n"
            + "  <identifier type=\"doi\"> </identifier>\n  <group>\n    <string> x </string>\n  </group>\n</values>";
        ObjectNode json = xml2json(new SerializerSettings(), xml);

        // a xs:string keeps it, a xs:token is empty; between the children of element-only content it's formatting
        assertEquals("{\"string\":\"   \",\"token\":\"\",\"identifier\":{\"@type\":\"doi\",\"$\":\" \"},"
            + "\"group\":{\"string\":[\" x \"]}}", json.toString());
        assertValid(new SerializerSettings(), json);
    }

    @Test
    public void simpleContent() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\"><identifier type=\" urn \">  urn:x </identifier></values>";
        ObjectNode json = xml2json(new SerializerSettings(), xml);

        assertEquals("{\"identifier\":{\"@type\":\"urn\",\"$\":\"  urn:x \"}}", json.toString());
        assertValid(new SerializerSettings(), json);
    }

    @Test
    public void mixedContentIsKept() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\"><text>\n  Open <b> S  </b>\n<b>x</b> source\n</text></values>";

        ObjectNode json = xml2json(new SerializerSettings(), xml);
        // the text of mixed content is kept, the text of a typed element inside it normalized by its type
        assertEquals("{\"text\":{\"$content\":[\"\\n  Open \",{\"$name\":\"b\",\"$content\":[\"S\"]},\"\\n\","
            + "{\"$name\":\"b\",\"$content\":[\"x\"]},\" source\\n\"]}}", json.toString());
        assertValid(new SerializerSettings(), json);
        assertEquals("<values xmlns=\"" + NS + "\"><text>\n  Open <b>S</b>\n<b>x</b> source\n</text></values>",
            json2xml(new SerializerSettings(), json));

        // an XML string keeps the content as it is
        SerializerSettings utf8 = SerializerSettings.builder()
            .mixedContentHandling(MixedContentHandling.UTF_8_ENCODING).build();
        ObjectNode utf8Json = xml2json(utf8, xml);
        assertEquals("{\"text\":{\"$content\":\"\\n  Open <b xmlns=\\\"" + NS + "\\\"> S  </b>\\n<b xmlns=\\\"" + NS
            + "\\\">x</b> source\\n\"}}", utf8Json.toString());
        assertValid(utf8, utf8Json);
        assertEquals(xml, json2xml(utf8, utf8Json));
    }

    @Test
    public void xsAnyContentIsKept() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" xmlns:o=\"urn:o\" o:a=\" x \"><any>\n"
            + "  <o:foo o:b=\" y \">\n    <o:bar>  z  </o:bar>\n  </o:foo>\n</any></values>";
        ObjectNode json = xml2json(new SerializerSettings(), xml);

        // no type: the values are kept, whitespace between child elements is formatting
        assertEquals("{\"@o:a\":\" x \",\"any\":{\"o:foo\":{\"@xmlns:o\":\"urn:o\",\"@o:b\":\" y \","
            + "\"o:bar\":{\"$\":\"  z  \"}}}}", json.toString());

        // also a single space
        String spaced = "<values xmlns=\"" + NS + "\" xmlns:o=\"urn:o\"><any><o:foo> <o:bar>z</o:bar> </o:foo>"
            + "<o:baz> </o:baz></any></values>";
        ObjectNode spacedJson = xml2json(new SerializerSettings(), spaced);
        assertEquals("{\"any\":{\"o:foo\":{\"@xmlns:o\":\"urn:o\",\"o:bar\":{\"$\":\"z\"}},"
            + "\"o:baz\":{\"@xmlns:o\":\"urn:o\",\"$\":\" \"}}}", spacedJson.toString());
    }

    @Test
    public void xsAnyInMixedContentIsKept() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" xmlns:o=\"urn:o\"><mixedAny><o:p><o:b>Open</o:b> <o:i>Source</o:i>\n"
            + "<o:i>x</o:i></o:p></mixedAny></values>";

        // the whitespace between inline elements separates words, also inside an element without type
        for (MixedContentHandling handling : MixedContentHandling.values()) {
            SerializerSettings settings = SerializerSettings.builder().mixedContentHandling(handling).build();
            ObjectNode json = xml2json(settings, xml);
            assertValid(settings, json);
            Document document = new SAXBuilder().build(new StringReader(json2xml(settings, json)));
            assertEquals("Open Source\nx", document.getRootElement().getValue(), handling + ": " + json);
        }
    }

    @Test
    public void whitespaceOnlyValuesAreOmitted() throws Exception {
        SerializerSettings omit = SerializerSettings.builder()
            .emptyValueHandling(EmptyValueHandling.OMIT_OPTIONAL).build();

        // empty for a type which collapses whitespace: text, simple content and attributes
        assertEquals("<values xmlns=\"" + NS + "\" />", json2xml(omit, """
            { "@code": " ", "token": " ", "code": "\\n ", "number": " ",
              "identifier": { "@type": " ", "$": "" } }"""));
        // content of a xs:string, also as member of a union
        assertEquals("<values xmlns=\"" + NS + "\" note=\" \"><string> </string><union> </union></values>",
            json2xml(omit, """
                { "@note": " ", "string": " ", "union": [" "] }"""));
        // values with content are written as they are
        assertEquals("<values xmlns=\"" + NS + "\" code=\" doi \"><token> a </token></values>", json2xml(omit, """
            { "@code": " doi ", "token": " a " }"""));
    }

    @Test
    public void nilElementHasNoText() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
            + "<nillable xsi:nil=\"true\" type=\"doi\">\n</nillable></values>";
        ObjectNode json = xml2json(new SerializerSettings(), xml);

        assertEquals("{\"nillable\":{\"@xsi:nil\":true,\"@type\":\"doi\"}}", json.toString());
        assertValid(new SerializerSettings(), json);
    }

    private static ObjectNode xml2json(SerializerSettings settings, String xml) throws Exception {
        return new Xml2JsonSerializer(xsd, settings).serialize(new SAXBuilder().build(new StringReader(xml)));
    }

    private static String json2xml(SerializerSettings settings, String json) throws Exception {
        return json2xml(settings, (ObjectNode) new ObjectMapper().readTree(json));
    }

    private static String json2xml(SerializerSettings settings, ObjectNode json) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("values", Namespace.getNamespace(NS)), List.of()));
        Document document = json2xml.serialize(json);
        return new XMLOutputter(Format.getRawFormat().setOmitDeclaration(true).setLineSeparator(LineSeparator.NONE))
            .outputString(document.getRootElement());
    }

    private static void assertValid(SerializerSettings settings, ObjectNode json) {
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings).generate(new XmlExpandedName("values", NS));
        Schema jsonSchema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(schema);
        assertEquals(List.of(), jsonSchema.validate(json), json.toString());
    }

}
