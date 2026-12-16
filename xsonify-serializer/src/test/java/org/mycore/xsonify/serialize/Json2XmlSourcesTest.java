package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;
import org.mycore.xsonify.xsd.XsdValidationError;
import org.mycore.xsonify.xsd.XsdValidator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Tests the JSON Pointers of {@link Json2XmlSerializer#serializeWithSources} and of the errors of json2xml.
 */
public class Json2XmlSourcesTest {

    private static final Namespace NS = Namespace.getNamespace("https://test.com/sources");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("sourcesTest.xsd");
    }

    @Test
    public void pointers() throws Exception {
        Json2XmlResult result = serialize(new SerializerSettings(), """
            {"@version": 1, "code": ["abc", "def"], "title": {"$": "T", "@lang": "de"}, "count": 3,
             "required": "r"}""");
        Element root = result.document().getRootElement();
        assertEquals("", result.pointerOf(root));
        assertEquals("/@version", result.pointerOf(root.getAttribute("version")));
        assertEquals("/code/1", result.pointerOf(root.getChildren("code", NS).get(1)));
        Element title = root.getChild("title", NS);
        assertEquals("/title", result.pointerOf(title));
        assertEquals("/title/$", result.textPointerOf(title));
        assertEquals("/title/@lang", result.pointerOf(title.getAttribute("lang")));
        // a plain value is its own text
        assertEquals("/count", result.textPointerOf(root.getChild("count", NS)));
    }

    @Test
    public void restoredFixedAttribute() throws Exception {
        Json2XmlResult result = serialize(SerializerSettings.forms(), """
            {"code": ["abc"], "title": {"$": "T"}, "required": "r"}""");
        Element title = result.document().getRootElement().getChild("title", NS);
        // no value in JSON: the element
        assertEquals("main", title.getAttributeValue("kind"));
        assertEquals("/title", result.pointerOf(title.getAttribute("kind")));
    }

    @Test
    public void rootWrapper() throws Exception {
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            SerializerSettings.builder().omitRootElement(false).build(),
            Json2XmlSerializer.Options.inferRoot(List.of()));
        Json2XmlResult result = json2xml.serializeWithSources(json("""
            {"root": {"code": ["abc"], "required": "r"}}"""));
        Element root = result.document().getRootElement();
        assertEquals("/root", result.pointerOf(root));
        assertEquals("/root/code/0", result.pointerOf(root.getChild("code", NS)));
    }

    @Test
    public void mixedContent() throws Exception {
        Json2XmlResult converted = serialize(new SerializerSettings(), """
            {"code": ["abc"], "note": {"$content": ["see ", {"$name": "b", "$content": ["xyz"]}, "."]},
             "required": "r"}""");
        Element note = converted.document().getRootElement().getChild("note", NS);
        assertEquals("/note/$content/1", converted.pointerOf(note.getChild("b", NS)));

        Json2XmlResult encoded = serialize(SerializerSettings.forms(), """
            {"code": ["abc"], "note": {"$content": "see <b>xyz</b>."}, "required": "r"}""");
        note = encoded.document().getRootElement().getChild("note", NS);
        // the elements of the string: the string
        assertEquals("/note/$content", encoded.pointerOf(note.getChild("b", NS)));
    }

    @Test
    public void validationErrors() throws Exception {
        Json2XmlResult result = serialize(SerializerSettings.forms(), """
            {"code": ["abc", "ABCD"], "title": {"$": "T", "@lang": "toolonglanguage"}, "count": "three"}""");
        List<XsdValidationError> errors = new XsdValidator(xsd).validate(result.document());
        List<String> pointers = errors.stream().map(result::pointerOf).toList();
        // pattern and type of the code, of the language, of the count; the missing required element at the root
        assertEquals(List.of("/code/1", "/code/1", "/title/@lang", "/title/@lang", "/count", "/count", ""), pointers,
            errors::toString);
    }

    @Test
    public void serializationErrors() throws Exception {
        // an undeclared prefix
        SerializationException prefix = assertThrows(SerializationException.class,
            () -> serialize(new SerializerSettings(), """
                {"code": ["abc"], "title": {"$": "T", "@foo:bar": "x"}, "required": "r"}"""));
        assertEquals("/title/@foo:bar", prefix.getJsonPointer());
        // a character XML doesn't allow
        SerializationException control = assertThrows(SerializationException.class,
            () -> serialize(new SerializerSettings(), """
                {"code": ["abc", "a\\u0001"], "required": "r"}"""));
        assertEquals("/code/1", control.getJsonPointer());
        // also without sources
        SerializationException plain = assertThrows(SerializationException.class,
            () -> json2xml(new SerializerSettings()).serialize(json("""
                {"code": ["abc"], "title": {"$": "a\\u0001"}, "required": "r"}""")));
        assertEquals("/title/$", plain.getJsonPointer());
    }

    @Test
    public void nestedArrays() throws Exception {
        Json2XmlResult result = serialize(new SerializerSettings(), """
            {"code": [["abc"], ["ABCD"]], "required": "r"}""");
        List<XsdValidationError> errors = new XsdValidator(xsd).validate(result.document());
        assertEquals(List.of("/code/1/0", "/code/1/0"), errors.stream().map(result::pointerOf).toList(),
            errors::toString);
    }

    @Test
    public void mixedContentText() throws Exception {
        // the text of an element in mixed content is in its own mixed content
        Json2XmlResult result = serialize(new SerializerSettings(), """
            {"code": ["abc"], "note": {"$content": ["see ", {"$name": "b", "$content": ["ABCD"]}]},
             "required": "r"}""");
        List<XsdValidationError> errors = new XsdValidator(xsd).validate(result.document());
        assertEquals(List.of("/note/$content/1/$content/0", "/note/$content/1/$content/0"),
            errors.stream().map(result::pointerOf).toList(), errors::toString);
    }

    @Test
    public void serializationErrorsOfKeys() throws Exception {
        // a key which is no child
        assertPointer("/foo", """
            {"code": ["abc"], "foo": ["a"], "required": "r"}""");
        assertPointer("/title/foo", """
            {"code": ["abc"], "title": {"$": "T", "foo": ["a"]}, "required": "r"}""");
        // an invalid namespace declaration
        assertPointer("/@xmlns:1x", """
            {"@xmlns:1x": "urn:x", "code": ["abc"], "required": "r"}""");
        assertPointer("/title/@xmlns:1x", """
            {"code": ["abc"], "title": {"$": "T", "@xmlns:1x": "urn:x"}, "required": "r"}""");
    }

    @Test
    public void serializationErrorsOfMixedContent() throws Exception {
        // a character XML doesn't allow
        assertPointer("/note/$content/1", """
            {"code": ["abc"], "note": {"$content": ["see ", "a\\u0001"]}, "required": "r"}""");
        // an element without name
        assertPointer("/note/$content/1", """
            {"code": ["abc"], "note": {"$content": ["see ", {"$content": ["abc"]}]}, "required": "r"}""");
        // neither a string nor an array
        assertPointer("/note/$content", """
            {"code": ["abc"], "note": {"$content": {}}, "required": "r"}""");
    }

    private static void assertPointer(String pointer, String json) {
        SerializationException exception = assertThrows(SerializationException.class,
            () -> serialize(new SerializerSettings(), json));
        assertEquals(pointer, exception.getJsonPointer(), exception::toString);
    }

    @Test
    public void sameDocument() throws Exception {
        String json = """
            {"@version": 1, "code": ["abc"], "title": {"$": "T", "@lang": "de"}, "required": "r"}""";
        Document plain = json2xml(new SerializerSettings()).serialize(json(json));
        Document withSources = serialize(new SerializerSettings(), json).document();
        assertEquals(new org.jdom2.output.XMLOutputter().outputString(plain),
            new org.jdom2.output.XMLOutputter().outputString(withSources));
    }

    private static Json2XmlResult serialize(SerializerSettings settings, String json) throws Exception {
        return json2xml(settings).serializeWithSources(json(json));
    }

    private static Json2XmlSerializer json2xml(SerializerSettings settings) {
        return new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName("root", NS), List.of()));
    }

    private static ObjectNode json(String json) throws Exception {
        return (ObjectNode) MAPPER.readTree(json);
    }

}
