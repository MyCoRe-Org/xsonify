package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import org.jdom2.Document;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Checks the JSON of the sample documents against the generated JSON Schema with many settings, and that the JSON
 * Schema rejects JSON xml2json doesn't write.
 */
public class JsonSchemaGeneratorIntegrationTest {

    private static final List<String> DOCUMENTS = List.of("/xml/mods-simple.xml",
        "/xml/jportal_jpjournal_00000109.xml", "/xml/openagrar_mods_00084602.xml", "/xml/bibthk_mods_00005057.xml",
        "/xml/test.xml");

    /**
     * A style other than the default: the JSON Schema writes the keys of the style, and its key patterns escape them.
     * The xmlns prefix starts with the attribute prefix, so a namespace declaration must not match an attribute.
     */
    private static final SerializerStyle CUSTOM_STYLE
        = new SerializerStyle("_", "_xmlns", "#text", "#content", "#name", "#order");

    @Test
    public void sampleDocuments() throws Exception {
        Map<String, SerializerSettings> settings = settings();
        for (String resource : DOCUMENTS) {
            Document xml = load(resource);
            Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
            assertTrue(JsonSchemaCheck.isValid(xsd, xml), resource + " is invalid, so its JSON isn't checked");
            for (Map.Entry<String, SerializerSettings> entry : settings.entrySet()) {
                System.out.println("json schema: " + resource + ", " + entry.getKey());
                JsonSchemaCheck.xml2json(xsd, entry.getValue(), xml);
            }
            for (String name : List.of("default", "everything document dependent")) {
                System.out.println("json schema: " + resource + ", " + name + ", custom style");
                JsonSchemaCheck.xml2json(xsd, settings.get(name), CUSTOM_STYLE, xml);
            }
        }
    }

    @Test
    public void allRoots() throws Exception {
        Document xml = load("/xml/bibthk_mods_00005057.xml");
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = SerializerSettings.builder().omitRootElement(false).build();
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings).generate();
        assertTrue(schema.has("anyOf"));
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        assertEquals(List.of(), JsonSchemaCheck.validate(schema, json));

        assertThrows(IllegalArgumentException.class,
            () -> new JsonSchemaGenerator(xsd, settings).generate(new XmlExpandedName("unknown", "")));
    }

    @Test
    public void invalidJson() throws Exception {
        Document xml = load("/xml/jportal_jpjournal_00000109.xml");
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = new SerializerSettings();
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings).generate(new XmlExpandedName("mycoreobject", ""));
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        assertEquals(List.of(), JsonSchemaCheck.validate(schema, json));

        // an unknown key
        assertInvalid(schema, json, j -> j.put("unknown", 1));
        // a required child element
        assertInvalid(schema, json, j -> j.remove("metadata"));
        // a required attribute
        assertInvalid(schema, json, j -> j.remove("@ID"));
        // a string attribute as number
        assertInvalid(schema, json, j -> j.put("@ID", 5));
        // a single child as array
        assertInvalid(schema, json, j -> j.set("metadata", j.arrayNode().add(j.get("metadata"))));
        // a repeatable child as single object
        assertInvalid(schema, json, j -> {
            ObjectNode children = (ObjectNode) j.get("structure").get("children");
            children.set("child", children.get("child").get(0));
        });
        // a fixed value
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("structure").get("children"))
            .put("@class", "MCRMetaLink"));
        // a number attribute as string
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("structure").get("children").get("child").get(0))
            .put("@inherited", "zero"));
        // a value which isn't in the enumeration (xlink:type keeps its prefix: the element has another type attribute)
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("structure").get("children").get("child").get(0))
            .put("@xlink:type", "link"));
        // an empty array of a required child (participant: minOccurs="1")
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("metadata").get("participants"))
            .set("participant", j.arrayNode()));
        // an empty array of an optional child is valid: json2xml writes no element for it (child: minOccurs="0")
        assertValid(schema, json, j -> ((ObjectNode) j.get("structure").get("children"))
            .set("child", j.arrayNode()));
        // the order key of an element whose children can't change their order
        assertInvalid(schema, json, j -> j.set("$order", j.arrayNode().add("structure")));
    }

    @Test
    public void invalidModsJson() throws Exception {
        Document xml = load("/xml/mods-simple.xml");
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = new SerializerSettings();
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings)
            .generate(new XmlExpandedName("mods", "http://www.loc.gov/mods/v3"));
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        assertEquals(List.of(), JsonSchemaCheck.validate(schema, json));

        // values which aren't in the enumeration
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("titleInfo").get(0)).put("@supplied", "no"));
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("titleInfo").get(0)).put("@usage", "secondary"));
        // a text where the schema has an element
        assertInvalid(schema, json, j -> ((ObjectNode) j.get("titleInfo").get(0)).put("title", "x"));
        // a plain value where the schema has an object
        assertInvalid(schema, json, j -> j.set("subject", j.arrayNode().add("x")));
    }

    /**
     * The pattern of a key whose prefix depends on the document doesn't match keys of other kinds: an element key
     * doesn't match an attribute ({@code @xlink:role} next to {@code mods:role}) or a namespace declaration
     * ({@code @xmlns:mods} next to {@code mods:mods}).
     */
    @Test
    public void keysOfOtherKinds() throws Exception {
        Document xml = new SAXBuilder().build(new StringReader("""
            <mods:modsCollection xmlns:mods="http://www.loc.gov/mods/v3" xmlns:xlink="http://www.w3.org/1999/xlink">
              <mods:mods>
                <mods:name xlink:role="http://example.org/author">
                  <mods:namePart>Doe</mods:namePart>
                  <mods:role><mods:roleTerm>aut</mods:roleTerm></mods:role>
                </mods:name>
              </mods:mods>
            </mods:modsCollection>
            """));
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        assertTrue(JsonSchemaCheck.isValid(xsd, xml));
        JsonSchemaCheck.xml2json(xsd, change(b -> b.elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)), xml);
        JsonSchemaCheck.xml2json(xsd, change(b -> b.elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .namespaceDeclaration(NamespaceDeclaration.ADD)), xml);
    }

    /**
     * With the default settings, a form can address every key of the JSON Schema as a property (e.g. by the scope of a
     * UI schema), and every key has one shape: no alternatives, except in mixed content. A key with a prefix of the
     * schema ({@code @xlink:type}, which keeps its prefix next to {@code @type}) is a property with that prefix.
     */
    @Test
    public void addressableKeys() throws Exception {
        for (String resource : List.of("/xml/mods-simple.xml", "/xml/jportal_jpjournal_00000109.xml",
            "/xml/bibthk_mods_00005057.xml")) {
            Document xml = load(resource);
            Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
            ObjectNode schema = new JsonSchemaGenerator(xsd).generate(
                new XmlExpandedName(xml.getRootElement().getName(), xml.getRootElement().getNamespaceURI()));
            List<String> problems = new ArrayList<>();
            checkAddressable(schema, "#", problems);
            assertEquals(List.of(), problems, resource);
        }
    }

    private static void checkAddressable(JsonNode node, String path, List<String> problems) {
        if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                checkAddressable(node.get(i), path + "/" + i, problems);
            }
            return;
        }
        if (!node.isObject()) {
            return;
        }
        if (node.has("anyOf") && !path.contains("/$content")) {
            problems.add("alternatives at " + path);
        }
        JsonNode patternProperties = node.get("patternProperties");
        if (patternProperties != null) {
            for (Map.Entry<String, JsonNode> patternEntry : patternProperties.properties()) {
                String pattern = patternEntry.getKey();
                // xsi attributes have the prefix of the document, a form doesn't write them
                if (pattern.contains("schemaLocation") || pattern.contains("noNamespaceSchemaLocation")) {
                    continue;
                }
                Pattern regex = Pattern.compile(pattern);
                JsonNode properties = node.get("properties");
                boolean addressable = properties != null && properties.properties().stream()
                    .anyMatch(property -> regex.matcher(property.getKey()).matches());
                if (!addressable) {
                    problems.add("only a pattern at " + path + ": " + pattern);
                }
            }
        }
        node.properties().forEach(entry -> checkAddressable(entry.getValue(), path + "/" + entry.getKey(), problems));
    }

    @Test
    public void xsdAnnotations() throws Exception {
        Document xml = load("/xml/jportal_jpjournal_00000109.xml");
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = new SerializerSettings();
        JsonSchemaGenerator generator = new JsonSchemaGenerator(xsd, settings);
        XmlExpandedName root = new XmlExpandedName("mycoreobject", "");
        assertFalse(generator.generate(root).toString().contains(JsonSchemaGenerator.XSD_KEYWORD));

        ObjectNode schema = generator.withXsdAnnotations(true).generate(root);
        // the root, an element of a named type, is inline
        assertEquals("mycoreobject", schema.at("/x-xsd/element").asText());
        assertEquals("MCRObject", schema.at("/x-xsd/type").asText());
        assertEquals("structure", schema.at("/properties/structure/x-xsd/element").asText());
        assertEquals("MCRObjectStructure", schema.at("/properties/structure/x-xsd/type").asText());
        // an element of an anonymous type
        assertTrue(schema.at("/$defs").properties().stream()
            .map(Map.Entry::getValue)
            .flatMap(def -> def.at("/properties").properties().stream())
            .map(Map.Entry::getValue)
            .anyMatch(property -> property.at("/x-xsd/element").isTextual()
                && property.at("/x-xsd/type").isMissingNode()));
        // an attribute of a built-in type
        assertEquals("ID", schema.at("/properties/@ID/x-xsd/attribute").asText());
        assertEquals("{http://www.w3.org/2001/XMLSchema}string", schema.at("/properties/@ID/x-xsd/type").asText());
        // a qualified attribute and its named type
        JsonNode child = schema.at("/$defs").properties().stream()
            .map(Map.Entry::getValue)
            .filter(def -> def.at("/properties/@xlink:type").isObject())
            .findFirst().orElseThrow();
        assertEquals("{http://www.w3.org/1999/xlink}type",
            child.at("/properties/@xlink:type/x-xsd/attribute").asText());

        // annotations don't change what is valid
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        assertEquals(List.of(), JsonSchemaCheck.validate(schema, json));
    }

    private static void assertValid(ObjectNode schema, ObjectNode json, Consumer<ObjectNode> change) {
        ObjectNode changed = json.deepCopy();
        change.accept(changed);
        assertEquals(List.of(), JsonSchemaCheck.validate(schema, changed), changed.toString());
    }

    private static void assertInvalid(ObjectNode schema, ObjectNode json, Consumer<ObjectNode> change) {
        ObjectNode changed = json.deepCopy();
        change.accept(changed);
        assertFalse(JsonSchemaCheck.validate(schema, changed).isEmpty(), "valid: " + changed);
    }

    private static Map<String, SerializerSettings> settings() {
        SerializerSettings defaults = new SerializerSettings();
        Map<String, SerializerSettings> cases = new LinkedHashMap<>();
        cases.put("default", defaults);
        cases.put("include root element", change(b -> b.omitRootElement(false)));
        cases.put("single or array", change(b -> b.jsonStructure(JsonStructure.SINGLE_OR_ARRAY)));
        cases.put("enforce array", change(b -> b.jsonStructure(JsonStructure.ENFORCE_ARRAY)));
        cases.put("always wrap", change(b -> b.plainTextHandling(PlainTextHandling.ALWAYS_WRAP)));
        cases.put("simplify if possible", change(b -> b.plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)));
        cases.put("retain prefixes", change(b -> b.elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)));
        cases.put("utf-8 mixed content", change(b -> b.mixedContentHandling(MixedContentHandling.UTF_8_ENCODING)));
        cases.put("add namespaces", change(b -> b.namespaceDeclaration(NamespaceDeclaration.ADD)));
        cases.put("omit namespaces", change(b -> b.namespaceDeclaration(NamespaceDeclaration.OMIT)));
        cases.put("add namespaces where declared", change(b -> b.namespaceDeclaration(NamespaceDeclaration.ADD)
            .additionalNamespaceDeclarationStrategy(AdditionalNamespaceDeclarationStrategy.NONE)));
        cases.put("add namespaces to the root", change(b -> b.namespaceDeclaration(NamespaceDeclaration.ADD)
            .additionalNamespaceDeclarationStrategy(AdditionalNamespaceDeclarationStrategy.MOVE_TO_ROOT)));
        cases.put("additional namespaces to the root", change(b -> b
            .additionalNamespaceDeclarationStrategy(AdditionalNamespaceDeclarationStrategy.MOVE_TO_ROOT)));
        cases.put("xs:any in the namespace of the parent",
            change(b -> b.xsAnyNamespaceStrategy(XsAnyNamespaceStrategy.USE_PARENT)));
        cases.put("omit fixed attributes in json",
            change(b -> b.fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)));
        cases.put("forms", SerializerSettings.forms());
        cases.put("everything document dependent", change(b -> b.omitRootElement(false)
            .jsonStructure(JsonStructure.SINGLE_OR_ARRAY)
            .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)
            .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .namespaceDeclaration(NamespaceDeclaration.ADD)));
        return cases;
    }

    private static SerializerSettings change(UnaryOperator<SerializerSettings.Builder> change) {
        return change.apply(SerializerSettings.builder()).build();
    }

    private static Document load(String resource) throws Exception {
        return new SAXBuilder().build(JsonSchemaGeneratorIntegrationTest.class.getResource(resource));
    }

}
