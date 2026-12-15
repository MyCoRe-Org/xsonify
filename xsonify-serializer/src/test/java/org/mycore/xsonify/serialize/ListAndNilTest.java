package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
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
 * The values of list types are JSON arrays, an element with {@code xsi:nil} is null.
 */
public class ListAndNilTest {

    private static final String NS = "https://test.com/value";

    private static final String XSI = "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("valueTest.xsd");
    }

    @Test
    public void lists() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" tags=\"a  b\" codes=\"1\">"
            + "<numbers> 1 2\n3 </numbers><numbers>4</numbers><numbers/>"
            + "<pair>5 6</pair><flags>true 0</flags><union>1 2</union></values>";
        ObjectNode json = xml2json(xml);
        assertEquals("{\"@tags\":[\"a\",\"b\"],\"@codes\":[1],\"numbers\":[[1,2,3],[4],[]],\"pair\":[5,6],"
            + "\"flags\":[true,false],\"union\":\"1 2\"}", json.toString());
        assertValid(json);
        // the items are separated by a space, booleans and numbers are canonical
        assertEquals("<values xmlns=\"" + NS + "\" tags=\"a b\" codes=\"1\">"
            + "<numbers>1 2 3</numbers><numbers>4</numbers><numbers />"
            + "<pair>5 6</pair><flags>true false</flags><union>1 2</union></values>", json2xml(json));
    }

    @Test
    public void singleOrArray() throws Exception {
        SerializerSettings settings = new SerializerSettingsBuilder()
            .jsonStructure(SerializerSettings.JsonStructure.SINGLE_OR_ARRAY).build();
        String xml = "<values xmlns=\"" + NS + "\"><numbers>1 2</numbers><pair>5 6</pair></values>";
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(document(xml));
        // one element: its list, not two elements
        assertEquals("{\"numbers\":[1,2],\"pair\":[5,6]}", json.toString());
        assertValid(settings, json);
        assertEquals(xml, json2xml(settings, json));

        String repeated = "<values xmlns=\"" + NS + "\"><numbers>1 2</numbers><numbers>3</numbers></values>";
        ObjectNode repeatedJson = new Xml2JsonSerializer(xsd, settings).serialize(document(repeated));
        assertEquals("{\"numbers\":[[1,2],[3]]}", repeatedJson.toString());
        assertValid(settings, repeatedJson);
        assertEquals(repeated, json2xml(settings, repeatedJson));
    }

    @Test
    public void emptyArray() throws Exception {
        String empty = "<values xmlns=\"" + NS + "\" />";
        ObjectMapper mapper = new ObjectMapper();
        // a child that is always an array: no element, xml2json writes one empty list as [[]]
        assertEquals(empty, json2xml((ObjectNode) mapper.readTree("{\"numbers\":[]}")));
        assertEquals("<values xmlns=\"" + NS + "\"><numbers /></values>",
            json2xml((ObjectNode) mapper.readTree("{\"numbers\":[[]]}")));
        // a child the type doesn't have: no element
        assertEquals(empty, json2xml((ObjectNode) mapper.readTree("{\"unknown\":[]}")));

        // a single child: one element with an empty list
        String xml = "<values xmlns=\"" + NS + "\"><flags /></values>";
        ObjectNode json = xml2json(xml);
        assertEquals("{\"flags\":[]}", json.toString());
        assertEquals(xml, json2xml(json));

        // single or array: one element with an empty list
        SerializerSettings settings = new SerializerSettingsBuilder()
            .jsonStructure(SerializerSettings.JsonStructure.SINGLE_OR_ARRAY).build();
        String numbers = "<values xmlns=\"" + NS + "\"><numbers /></values>";
        ObjectNode numbersJson = new Xml2JsonSerializer(xsd, settings).serialize(document(numbers));
        assertEquals("{\"numbers\":[]}", numbersJson.toString());
        assertEquals(numbers, json2xml(settings, numbersJson));
    }

    @Test
    public void nil() throws Exception {
        String xml = "<values xmlns=\"" + NS + "\" " + XSI + ">"
            + "<measure>1.5</measure><measure xsi:nil=\"true\" /><comment xsi:nil=\"true\" lang=\"de\" /></values>";
        ObjectNode json = xml2json(xml);
        // with another attribute: an object
        assertEquals("{\"measure\":[1.5,null],\"comment\":{\"@xsi:nil\":true,\"@lang\":\"de\"}}", json.toString());
        assertValid(json);
        assertEquals(xml, json2xml(json));

        String single = "<values xmlns=\"" + NS + "\" " + XSI + "><comment xsi:nil=\"true\" /></values>";
        ObjectNode singleJson = xml2json(single);
        assertEquals("{\"comment\":null}", singleJson.toString());
        assertValid(singleJson);
        // the namespace is declared where it is used
        assertEquals("<values xmlns=\"" + NS + "\"><comment " + XSI + " xsi:nil=\"true\" /></values>",
            json2xml(singleJson));
    }

    @Test
    public void nilWithContent() throws Exception {
        // invalid: a nil element has no content. The content isn't dropped, so the element can't be null
        for (String element : List.of(
            "<comment " + XSI + " xsi:nil=\"true\">text</comment>",
            "<measure " + XSI + " xsi:nil=\"true\">1.5</measure>",
            "<person " + XSI + " xsi:nil=\"true\"><name>n</name></person>")) {
            String xml = "<values xmlns=\"" + NS + "\">" + element + "</values>";
            ObjectNode json = xml2json(xml);
            assertEquals(xml, json2xml(json), json.toString());
        }
    }

    @Test
    public void nilWithRequiredChild() throws Exception {
        // a nil element has no content: the required child is missing
        String xml = "<values xmlns=\"" + NS + "\"><person " + XSI + " xsi:nil=\"true\" id=\"1\" /></values>";
        ObjectNode json = xml2json(xml);
        assertEquals("{\"person\":{\"@xsi:nil\":true,\"@id\":\"1\"}}", json.toString());
        assertValid(json);
        assertEquals(xml, json2xml(json));
    }

    @Test
    public void nilXsAnyContent() throws Exception {
        // the namespace of xs:any content isn't in the schema, so the element keeps its declaration and isn't null
        for (String ns : List.of(NS, "urn:other")) {
            String xml = "<values xmlns=\"" + NS + "\" " + XSI + "><any>"
                + "<x xmlns=\"" + ns + "\" xsi:nil=\"true\" /></any></values>";
            ObjectNode json = xml2json(xml);
            assertEquals("{\"any\":{\"x\":{\"@xmlns\":\"" + ns + "\",\"@xsi:nil\":true}}}", json.toString());
            assertValid(json);
            assertEquals(new XMLOutputter().outputString(document(xml).getRootElement().getChild("any", Namespace
                .getNamespace(NS)).getChildren().getFirst()), new XMLOutputter().outputString(json2xmlDocument(json)
                .getRootElement().getChild("any", Namespace.getNamespace(NS)).getChildren().getFirst()));
        }
        // without namespace: null
        String xml = "<v:values xmlns:v=\"" + NS + "\"><v:any><x " + XSI + " xsi:nil=\"true\" /></v:any></v:values>";
        ObjectNode json = xml2json(xml);
        assertEquals("{\"any\":{\"x\":null}}", json.toString());
        assertValid(json);
        assertEquals("<values xmlns=\"" + NS + "\"><any><x xmlns=\"\" " + XSI + " xsi:nil=\"true\" /></any></values>",
            json2xml(json));
    }

    @Test
    public void nullNotNillable() throws Exception {
        ObjectNode json = (ObjectNode) new ObjectMapper().readTree("{\"pair\":null}");
        SerializationException exception = assertThrows(SerializationException.class, () -> json2xml(json));
        assertEquals("'pair' is null, but the element is not nillable.", exception.getMessage());
    }

    @Test
    public void invalid() throws Exception {
        Schema schema = schema(new SerializerSettings());
        ObjectMapper mapper = new ObjectMapper();
        for (String json : List.of(
            "{\"pair\":[5]}",             // length 2
            "{\"numbers\":[\"1 2\"]}",    // items, not the text
            "{\"numbers\":[[\"x\"]]}",    // int items
            "{\"@codes\":\"1\"}",         // an array
            "{\"pair\":null}")) {         // not nillable
            assertFalse(schema.validate(mapper.readTree(json)).isEmpty(), json);
        }
    }

    private static ObjectNode xml2json(String xml) throws Exception {
        return new Xml2JsonSerializer(xsd).serialize(document(xml));
    }

    private static String json2xml(ObjectNode json) throws Exception {
        return json2xml(new SerializerSettings(), json);
    }

    private static String json2xml(SerializerSettings settings, ObjectNode json) throws Exception {
        return new XMLOutputter(Format.getRawFormat().setOmitDeclaration(true))
            .outputString(json2xmlDocument(settings, json).getRootElement());
    }

    private static Document json2xmlDocument(ObjectNode json) throws Exception {
        return json2xmlDocument(new SerializerSettings(), json);
    }

    private static Document json2xmlDocument(SerializerSettings settings, ObjectNode json) throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("values", Namespace.getNamespace(NS)), List.of()));
        return json2xml.serialize(json);
    }

    private static Document document(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml));
    }

    private static void assertValid(ObjectNode json) {
        assertValid(new SerializerSettings(), json);
    }

    private static void assertValid(SerializerSettings settings, ObjectNode json) {
        assertEquals(List.of(), schema(settings).validate(json), json.toString());
    }

    private static Schema schema(SerializerSettings settings) {
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings).generate(new XmlExpandedName("values", NS));
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(schema);
    }

}
