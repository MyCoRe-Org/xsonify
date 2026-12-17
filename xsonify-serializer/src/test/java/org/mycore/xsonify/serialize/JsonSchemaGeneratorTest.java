package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.StringReader;
import java.util.List;

import org.jdom2.Document;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;
import org.mycore.xsonify.xsd.XsdValidator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

public class JsonSchemaGeneratorTest {

    private static final String NS = "https://test.com/jsonModel";

    private static final XmlExpandedName DOCUMENT = new XmlExpandedName("document", NS);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("jsonModelTest.xsd");
    }

    /**
     * The schema of the test schema of the first JSON model (PR #3), checked by hand.
     */
    @Test
    public void jsonModelBuilder() throws Exception {
        Xsd builderXsd = XsdUtil.getXsdFromResource("jsonModelBuilder.xsd");
        ObjectNode schema = new JsonSchemaGenerator(builderXsd)
            .generate(new XmlExpandedName("root", "https://test.com/jsonModelBuilderTest"));
        try (InputStream expected = resource("jsonModelBuilder.schema.json")) {
            assertEquals(MAPPER.readTree(expected), schema, schema.toPrettyString());
        }
        Document xml;
        try (InputStream document = resource("jsonModelBuilder.xml")) {
            xml = new SAXBuilder().build(document);
        }
        ObjectNode json = new Xml2JsonSerializer(builderXsd).serialize(xml);
        assertEquals(List.of(), REGISTRY.getSchema(schema).validate(json), json.toPrettyString());
    }

    @Test
    public void defaults() {
        ObjectNode schema = generate(new SerializerSettings());
        assertEquals(JsonSchemaGenerator.SCHEMA_DIALECT, schema.get("$schema").asText());
        // the root element is inline, not a reference
        assertFalse(schema.has("$ref"));
        assertFalse(schema.get("$defs").has("document"));
        assertEquals("object", schema.get("type").asText());
        assertEquals(List.of("author", "section"), strings(schema.get("required")));
        assertFalse(schema.get("additionalProperties").asBoolean());
        // the root can have the schema location
        assertTrue(schema.get("patternProperties").has("^(?!@xmlns)@[^:]+:noNamespaceSchemaLocation$"));

        JsonNode properties = schema.get("properties");
        assertEquals("array", properties.get("author").get("type").asText());
        // a required child has at least one item, an optional one can be empty
        assertEquals(1, properties.get("author").get("minItems").asInt());
        assertNull(def(schema, "personType").at("/properties/email/minItems").numberValue());
        assertEquals("array", def(schema, "personType").at("/properties/email/type").asText());
        assertEquals("#/$defs/personType", properties.get("editor").get("$ref").asText());
        assertEquals("number", properties.get("@version").get("type").asText());
        // the prefix tells the elements apart, it is the one of the document
        assertTrue(schema.get("patternProperties").has("^(?!@xmlns|@)(?:[^:]+:)?sameName$"));
        assertTrue(schema.get("patternProperties").has("^(?!@xmlns)@[^:]+:sameAttribute$"));

        JsonNode person = def(schema, "personType");
        assertEquals(List.of("@id", "@kind", "name"), strings(person.get("required")));
        assertEquals("person", person.get("properties").get("@kind").get("const").asText());
        assertEquals("boolean", person.get("properties").get("@active").get("type").asText());
        assertEquals("integer", person.get("properties").get("age").get("type").asText());
        assertTrue(person.get("properties").has("$order"));
        // no schema location below the root
        assertNull(person.get("patternProperties"));
    }

    @Test
    public void values() {
        ObjectNode schema = generate(new SerializerSettings());
        assertEquals(0, def(schema, "percent").get("minimum").asInt());
        assertEquals(100, def(schema, "percent").get("maximum").asInt());
        assertEquals("integer", def(schema, "percent").get("type").asText());
        // numbers, as xml2json writes them
        assertEquals(0.5, def(schema, "rating").get("enum").get(0).asDouble());
        assertEquals(1.5, def(schema, "rating").get("enum").get(1).asDouble());
        assertEquals(3, def(schema, "code").get("minLength").asInt());
        assertEquals(3, def(schema, "code").get("maxLength").asInt());

        JsonNode document = schema;
        // INF, -INF and NaN are strings, checked by a pattern, which applies only to strings
        JsonNode measure = document.get("properties").get("measure");
        assertEquals(List.of("number", "string"), strings(measure.get("anyOf").get(0).get("type")));
        assertTrue(measure.get("anyOf").get(0).get("pattern").asText().contains("INF|-INF|NaN"));
        // nillable
        assertEquals("null", measure.get("anyOf").get(1).get("type").asText());
        // a list is an array of its items
        assertEquals("array", def(schema, "codes").get("type").asText());
        assertEquals("integer", def(schema, "codes").get("items").get("type").asText());
    }

    @Test
    public void validate() throws Exception {
        ObjectNode schema = generate(new SerializerSettings());
        assertValid(schema, """
            {"author": [{"@id": "a1", "@kind": "person", "name": "A", "age": 42}],
             "section": [{"title": {"$": "T", "@lang": "de"}, "section": [{"title": {"$": "S"}}]}],
             "sn1:sameName": "x", "@level": 100, "@rating": 1.5, "@code": "abc", "measure": "INF"}""");
        // an empty array of an optional child, as a form leaves it
        assertValid(schema, """
            {"author": [{"@id": "a1", "@kind": "person", "name": "A", "email": []}],
             "section": [{"title": {"$": "T"}, "section": []}], "sameName": "x"}""");
        // of a required child
        assertInvalid(schema, """
            {"author": [{"@id": "a1", "@kind": "person", "name": "A"}], "section": [], "sameName": "x"}""");
        assertInvalid(schema, """
            {"author": [], "section": [{"title": {"$": "T"}}], "sameName": "x"}""");
        assertInvalid(schema, """
            {"author": [{"@id": "a1", "@kind": "person", "name": "A"}], "section": [{"title": {"$": "T"}}],
             "sameName": "x", "@level": 101}""");
        assertInvalid(schema, """
            {"author": [{"@id": "a1", "@kind": "person", "name": "A"}], "section": [{"title": {"$": "T"}}],
             "sameName": "x", "@code": "abcd"}""");
        assertInvalid(schema, """
            {"author": [{"@id": "a1", "@kind": "other", "name": "A"}], "section": [{"title": {"$": "T"}}],
             "sameName": "x"}""");
    }

    @Test
    public void nillable() {
        ObjectNode schema = generate(SerializerSettings.builder()
            .plainTextHandling(PlainTextHandling.ALWAYS_WRAP).build());
        // the definition of the type of the nillable element measure
        JsonNode measure = def(schema, "double-nillable");
        assertTrue(measure.get("patternProperties").has("^(?!@xmlns)@[^:]+:nil$"));
        assertEquals("#/$defs/double-nillable",
            schema.get("properties").get("measure").get("anyOf").get(0).get("$ref").asText());
        // weight has the same type, but isn't nillable
        assertNull(def(schema, "double").get("patternProperties"));
        assertEquals("#/$defs/double", schema.get("properties").get("weight").get("$ref").asText());
        assertNull(def(schema, "personType").get("patternProperties"));
    }

    @Test
    public void fixedAttributesOmitted() {
        ObjectNode schema = generate(SerializerSettings.builder()
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON).build());
        JsonNode person = def(schema, "personType");
        assertFalse(person.get("properties").has("@kind"));
        assertEquals(List.of("@id", "name"), strings(person.get("required")));
    }

    @Test
    public void anyAndMixedContent() {
        ObjectNode schema = generate(new SerializerSettings());
        JsonNode extension = def(schema, "extension");
        // xs:any: open
        assertNull(extension.get("additionalProperties"));
        assertTrue(extension.get("patternProperties").has("^@"));

        JsonNode note = def(schema, "note");
        assertEquals(List.of("$content"), strings(note.get("required")));
        JsonNode items = note.get("properties").get("$content").get("items").get("anyOf");
        assertEquals("string", items.get(0).get("type").asText());
        assertEquals("#/$defs/string-mixed", items.get(1).get("$ref").asText());
        assertEquals("em", items.get(1).get("properties").get("$name").get("const").asText());

        ObjectNode encoded = generate(SerializerSettings.builder()
            .mixedContentHandling(MixedContentHandling.UTF_8_ENCODING).build());
        JsonNode encodedNote = def(encoded, "note");
        assertEquals("string", encodedNote.get("properties").get("$content").get("type").asText());
        assertNull(encodedNote.get("required"));
    }

    @Test
    public void documentDependentSettings() {
        ObjectNode singleOrArray = generate(SerializerSettings.builder()
            .jsonStructure(JsonStructure.SINGLE_OR_ARRAY).build());
        JsonNode author = singleOrArray.get("properties").get("author");
        assertEquals("#/$defs/personType", author.get("anyOf").get(0).get("$ref").asText());
        assertEquals(2, author.get("anyOf").get(1).get("minItems").asInt());
        // not repeatable: always single
        assertEquals("#/$defs/personType",
            singleOrArray.get("properties").get("editor").get("$ref").asText());

        ObjectNode simplify = generate(SerializerSettings.builder()
            .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE).build());
        JsonNode editor = simplify.get("properties").get("editor");
        assertEquals("string", editor.get("anyOf").get(0).get("type").asText());
        assertEquals("#/$defs/personType", editor.get("anyOf").get(1).get("$ref").asText());

        ObjectNode namespaces = generate(SerializerSettings.builder()
            .namespaceDeclaration(NamespaceDeclaration.ADD).build());
        JsonNode person = def(namespaces, "personType");
        assertEquals("string", person.get("properties").get("@xmlns").get("type").asText());
        assertTrue(person.get("patternProperties").has("^@xmlns:"));

        ObjectNode wrapped = generate(SerializerSettings.builder().omitRootElement(false).build());
        assertEquals(List.of("document"), strings(wrapped.get("required")));
        assertEquals("object", wrapped.get("type").asText());
        assertEquals(List.of("author", "section"), strings(wrapped.at("/properties/document/required")));
        assertFalse(wrapped.get("$defs").has("document"));
    }

    /**
     * Every root element is an inline alternative, and the root is an object, whether the JSON has the root element
     * or not.
     */
    @Test
    public void severalRoots() throws Exception {
        Xsd repeated = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        ObjectNode schema = new JsonSchemaGenerator(repeated).generate();
        assertEquals("object", schema.get("type").asText());
        assertFalse(schema.has("$ref"));
        assertEquals(2, schema.get("anyOf").size());
        schema.get("anyOf").forEach(root -> {
            assertEquals("object", root.get("type").asText(), root.toPrettyString());
            assertFalse(root.has("$ref"));
        });
        assertValid(schema, """
            {"a": [1, 2], "b": "x", "$order": ["a", "b", "a"]}""");

        ObjectNode wrapped = new JsonSchemaGenerator(repeated, SerializerSettings.builder()
            .omitRootElement(false).build()).generate();
        assertEquals("object", wrapped.get("type").asText());
        assertEquals(2, wrapped.get("anyOf").size());
        wrapped.get("anyOf").forEach(root -> assertFalse(root.get("properties").properties().iterator().next()
            .getValue().has("$ref"), root.toPrettyString()));
        assertValid(wrapped, """
            {"root": {"a": [1, 2], "b": "x", "$order": ["a", "b", "a"]}}""");
        assertInvalid(wrapped, """
            {"other": {}}""");
    }

    /**
     * The same element declared twice with different types: both serializers reject it, so the schema allows no
     * value for it.
     */
    @Test
    public void ambiguousChild() throws Exception {
        Xsd repeated = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        String ns = "https://test.com/repeated";
        ObjectNode schema = new JsonSchemaGenerator(repeated).generate(new XmlExpandedName("invalid", ns));
        JsonNode a = schema.get("properties").get("a");
        assertTrue(a.get("not").isEmpty(), a.toPrettyString());
        // a is required, so no object is valid: no document with this root can be serialized
        assertInvalid(schema, """
            {"a": ["x"]}""");
        // the same type twice: not ambiguous
        ObjectNode same = new JsonSchemaGenerator(repeated).generate(new XmlExpandedName("root", ns));
        assertValid(same, """
            {"a": [1, 2], "b": "x", "$order": ["a", "b", "a"]}""");
    }

    /**
     * A generator created from a serializer uses its schema, settings and style.
     */
    @Test
    public void fromSerializer() {
        SerializerSettings settings = SerializerSettings.builder().omitRootElement(false)
            .jsonStructure(JsonStructure.SINGLE_OR_ARRAY).build();
        SerializerStyle style = new SerializerStyle("_", "_xmlns", "#text", "#content", "#name", "#order");
        ObjectNode expected = new JsonSchemaGenerator(xsd, settings, style).generate(DOCUMENT);
        Xml2JsonSerializer xml2json = new Xml2JsonSerializer(xsd, settings, style);
        assertEquals(expected, new JsonSchemaGenerator(xml2json).generate(DOCUMENT));
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xml2json, Json2XmlSerializer.Options.inferRoot(List.of()));
        assertEquals(expected, new JsonSchemaGenerator(json2xml).generate(DOCUMENT));
        assertEquals(expected, new JsonSchemaGenerator(new Xml2JsonSerializer(json2xml)).generate(DOCUMENT));
    }

    @Test
    public void patterns() throws Exception {
        Xsd patternXsd = XsdUtil.getXsdFromResource("patternTest.xsd");
        ObjectNode schema = new JsonSchemaGenerator(patternXsd)
            .generate(new XmlExpandedName("root", "https://test.com/pattern"));
        assertEquals("^(?:\\p{Nd}{4}-\\p{Nd}{4}-\\p{Nd}{4}-\\p{Nd}{3}[\\p{Nd}X])$",
            def(schema, "orcid").get("pattern").asText());
        // both patterns, one as a lookahead
        assertTrue(def(schema, "testOrcid").get("pattern").asText().startsWith("^(?=(?:"));
        // no pattern besides an enumeration or for a number
        assertNull(def(schema, "color").get("pattern"));
        assertEquals(List.of("red", "green"), strings(def(schema, "color").get("enum")));
        // only the values of the enumeration which match the pattern
        assertEquals(List.of("red"), strings(def(schema, "redColor").get("enum")));
        assertNull(def(schema, "year").get("pattern"));
        // a list checks the pattern of its items
        assertEquals("#/$defs/orcid", def(schema, "orcids").get("items").get("$ref").asText());
        // built-in types with a pattern get a definition
        JsonNode root = schema.get("properties");
        assertEquals("#/$defs/ID", root.get("@id").get("$ref").asText());
        assertTrue(def(schema, "ID").has("pattern"));
        assertEquals("#/$defs/language", root.get("@lang").get("$ref").asText());
        // an anonymous type is inline
        assertEquals(5, root.get("@key").get("maxLength").asInt());
        assertTrue(root.get("@key").has("pattern"));

        assertValid(schema, """
            {"orcid": "0000-0002-1825-0097", "testOrcid": "0000-0002-1825-009X", "color": "red", "year": 2026,
             "orcids": ["0000-0002-1825-0097", "1234-5678-9012-3456"], "@id": "a1", "@lang": "de-DE",
             "@key": "abc"}""");
        assertInvalid(schema, """
            {"orcid": "0000-0002-1825-009"}""");
        assertInvalid(schema, """
            {"testOrcid": "1234-5678-9012-3456"}""");
        assertInvalid(schema, """
            {"orcids": ["0000-0002-1825-0097", "x"]}""");
        // an NCName doesn't start with a digit or contain a colon
        assertInvalid(schema, """
            {"@id": "1a"}""");
        assertInvalid(schema, """
            {"@key": "a:b"}""");
        assertInvalid(schema, """
            {"@lang": "toolonglanguage"}""");
        // xs:language collapses whitespace, xs:string doesn't
        assertValid(schema, """
            {"@lang": " de-DE\\n", "@key": " abc "}""");
        assertInvalid(schema, """
            {"orcid": " 0000-0002-1825-0097"}""");
    }

    /**
     * A union whose values are strings is one pattern with an alternative for each member, a union whose values are
     * numbers has the ranges of its members. Both without alternatives (anyOf), as far as possible: forms render them
     * as a choice.
     */
    @Test
    public void unions() throws Exception {
        Xsd unionXsd = XsdUtil.getXsdFromResource("unionTest.xsd");
        XmlExpandedName root = new XmlExpandedName("unions", "https://test.com/union");
        ObjectNode schema = new JsonSchemaGenerator(unionXsd).generate(root);
        // like xml:lang: a language, with whitespace around it as it collapses, or the empty string
        assertEquals("^(?:[ \\t\\n\\r]*(?:(?:[a-zA-Z]{1,8})(?:-[a-zA-Z0-9]{1,8})*)[ \\t\\n\\r]*|(?:))$",
            def(schema, "lang").get("pattern").asText());
        assertEquals("#/$defs/lang", schema.at("/properties/@lang/$ref").asText());
        assertTrue(def(schema, "dateType").get("pattern").asText().startsWith("^(?:(?:createdate|modifydate)|"));
        assertEquals(List.of("createdate", "mcr-x:y"), strings(def(schema, "someDateTypes").get("enum")));
        // the pattern of the union itself is a lookahead
        assertTrue(def(schema, "shortLangOrToken").get("pattern").asText().startsWith("^(?=[ \\t\\n\\r]*(?:"));
        // the values of the enumeration as xml2json writes them
        assertEquals(List.of("a b"), strings(def(schema, "someUris").get("enum")));
        // any string
        for (String name : List.of("shortDateType", "langOrString", "langOrCode", "hexOrLang", "someHexOrTokens",
            "hex", "countOrUnknown", "someCounts")) {
            assertEquals(MAPPER.readTree("{\"type\": \"string\"}"), def(schema, name), name);
        }
        assertEquals(MAPPER.readTree("""
            {"type": ["number", "string"], "pattern": "^[ \\\\t\\\\n\\\\r]*(?:INF|-INF|NaN)[ \\\\t\\\\n\\\\r]*$"}"""),
            def(schema, "number"));
        assertEquals("[1.5,\"INF\"]", def(schema, "someNumbers").get("enum").toString());
        // 0 and 1 of xs:boolean are numbers: in the range of xs:int, not of xs:positiveInteger
        assertEquals(List.of("integer", "string"), strings(def(schema, "flagOrInt").get("type")));
        assertFalse(def(schema, "flagOrInt").has("anyOf"));
        assertEquals(List.of("number", "string"), strings(def(schema, "flagOrPositive").get("type")));
        assertEquals(3, def(schema, "flagOrPositive").get("anyOf").size());
        assertEquals("number", def(schema, "percentOrPermille").get("type").asText());

        assertValid(schema, """
            {"@lang": "de-DE", "dateType": "mcr-x:y", "dateTypeOrLang": "", "someDateTypes": "createdate",
             "shortLangOrToken": " en-US ", "shortDateType": "mcr-abc:defghi", "langOrString": "x y", "langOrCode": "de de", "countOrUnknown": "-5",
             "someCounts": "2", "number": 1.5, "someNumbers": "INF", "flagOrPositive": 0, "flagOrInt": "true",
             "percentOrPermille": 500, "float": "-INF"}""");
        assertValid(schema, """
            {"@lang": " en\\n", "dateTypeOrLang": "en", "number": "NaN", "flagOrPositive": "false", "flagOrInt": -1,
             "float": 1.5}""");
        assertValid(schema, """
            {"@lang": "", "dateTypeOrLang": "createdate", "flagOrPositive": 5}""");
        assertInvalid(schema, """
            {"@lang": "de de"}""");
        assertInvalid(schema, """
            {"@lang": " "}""");
        assertInvalid(schema, """
            {"dateType": "mcr-x:y:z"}""");
        assertInvalid(schema, """
            {"dateType": "deletedate"}""");
        assertInvalid(schema, """
            {"dateTypeOrLang": "de de"}""");
        assertInvalid(schema, """
            {"someDateTypes": "modifydate"}""");
        assertInvalid(schema, """
            {"shortLangOrToken": "abcdef"}""");
        assertInvalid(schema, """
            {"number": "1.5"}""");
        assertInvalid(schema, """
            {"someNumbers": 2.5}""");
        assertInvalid(schema, """
            {"flagOrPositive": -1}""");
        assertInvalid(schema, """
            {"flagOrPositive": "1"}""");
        assertInvalid(schema, """
            {"flagOrInt": 1.5}""");
        assertInvalid(schema, """
            {"percentOrPermille": 1001}""");
        assertInvalid(schema, """
            {"float": "x"}""");

        // the JSON xml2json writes for valid documents
        Document xml = new SAXBuilder().build(new StringReader("""
            <unions xmlns="https://test.com/union" lang=" de ">
              <dateType>mcr-a:b</dateType><dateTypeOrLang/><someDateTypes>mcr-x:y</someDateTypes>
              <shortLangOrToken> x.y </shortLangOrToken><shortDateType>
                createdate
              </shortDateType>
              <hexOrLang>0a</hexOrLang><someHexOrTokens>0a</someHexOrTokens><hex>0a</hex><someUris>a  b</someUris><langOrString> x </langOrString><langOrCode>abc</langOrCode>
              <countOrUnknown> 05 </countOrUnknown><someCounts>01</someCounts><number> INF </number>
              <someNumbers>1.50</someNumbers><flagOrPositive> 1 </flagOrPositive><flagOrInt>true</flagOrInt>
              <percentOrPermille>50</percentOrPermille><float>NaN</float>
            </unions>"""));
        assertEquals(List.of(), new XsdValidator(unionXsd).validate(xml), "invalid test document");
        ObjectNode json = new Xml2JsonSerializer(unionXsd).serialize(xml);
        assertEquals(List.of(), REGISTRY.getSchema(schema).validate(json), json.toPrettyString());
    }

    private static ObjectNode generate(SerializerSettings settings) {
        return new JsonSchemaGenerator(xsd, settings).generate(DOCUMENT);
    }

    private static JsonNode def(ObjectNode schema, String name) {
        JsonNode def = schema.get("$defs").get(name);
        assertNotNull(def, () -> "no definition " + name + " in " + schema.toPrettyString());
        return def;
    }

    private static List<String> strings(JsonNode array) {
        List<String> strings = new java.util.ArrayList<>();
        array.forEach(node -> strings.add(node.asText()));
        return strings;
    }

    private static void assertValid(ObjectNode schema, String json) throws Exception {
        assertEquals(List.of(), REGISTRY.getSchema(schema).validate(MAPPER.readTree(json)));
    }

    private static void assertInvalid(ObjectNode schema, String json) throws Exception {
        assertFalse(REGISTRY.getSchema(schema).validate(MAPPER.readTree(json)).isEmpty(), json);
    }

    private static InputStream resource(String name) {
        return JsonSchemaGeneratorTest.class.getClassLoader().getResourceAsStream(name);
    }

}
