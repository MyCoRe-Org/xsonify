package org.mycore.xsonify.serialize;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.internal.model.JsonAttribute;
import org.mycore.xsonify.serialize.internal.model.JsonChild;
import org.mycore.xsonify.serialize.internal.model.JsonKey;
import org.mycore.xsonify.serialize.internal.model.JsonModel;
import org.mycore.xsonify.serialize.internal.model.JsonPrimitive;
import org.mycore.xsonify.serialize.internal.model.JsonRoot;
import org.mycore.xsonify.serialize.internal.model.JsonType;
import org.mycore.xsonify.serialize.internal.model.JsonType.TextForm;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdRegex;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition.Facet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Generates a JSON Schema (draft 2020-12) of the JSON {@link Xml2JsonSerializer} writes for the documents of an XML
 * schema with the same settings and style. Types used more than once are defined under {@code $defs}, recursive
 * types are referenced with {@code $ref}. The names of the definitions are derived from local names and numbered in
 * the order they are found; they can change when the XML schema changes, so they are not meant to be referenced from
 * outside the generated JSON Schema.
 * <p>
 * The root element is described inline at the root of the JSON Schema, not by a reference, so clients which don't
 * resolve a reference there, like the testers of JSON Forms, find its properties. The root is always an object
 * ({@code "type": "object"}); with several root elements it has one alternative ({@code anyOf}) for each.
 * </p>
 * <p>
 * The JSON Schema describes the output of xml2json for valid documents, not everything
 * {@link Json2XmlSerializer} accepts. It is as strict as the schema allows, with these limits:
 * </p>
 * <ul>
 *     <li>Parts which depend on the document are described loosely: keys with the prefix the document uses (prefix
 *     conflicts and {@link SerializerSettings.PrefixHandling#RETAIN_ORIGINAL}), a value which is single or an array
 *     ({@link SerializerSettings.JsonStructure#SINGLE_OR_ARRAY}), a value which is plain or an object
 *     ({@link SerializerSettings.PlainTextHandling#SIMPLIFY_IF_POSSIBLE}), namespace declarations, and the order
 *     key.</li>
 *     <li>Content of {@code xs:any} and attributes of {@code xs:anyAttribute} are not checked.</li>
 *     <li>Of the attributes of XML Schema instance, {@code xsi:schemaLocation} and
 *     {@code xsi:noNamespaceSchemaLocation} are allowed on the root element, {@code xsi:nil} on nillable elements.
 *     {@code xsi:type} isn't allowed: xsonify serializes an element with its declared type.</li>
 *     <li>Patterns ({@code xs:pattern}) are translated into regular expressions of ECMAScript by {@link XsdRegex},
 *     with its limits; a pattern it can't translate isn't checked. Patterns of lists aren't checked, and neither
 *     are patterns of types with an enumeration: it lists only the values which are valid for the type.</li>
 *     <li>A union whose values are strings, like {@code xml:lang}, is checked by one pattern with an alternative for
 *     each member: its pattern or the values of its enumeration. If a member has neither, has a length facet, is a
 *     list or has values of another JSON type (numbers or booleans written as strings), the union takes any string
 *     (checked only by a pattern of the union itself). A union with a pattern of its own whose members don't all
 *     collapse whitespace takes any string too: Xerces checks the content of an element with collapsed whitespace,
 *     xml2json keeps it. A union whose values are numbers is checked by the ranges and enumerations of its
 *     members.</li>
 *     <li>The values of an enumeration of strings are only checked if XML Schema compares them as text, like
 *     {@code xs:token}, not e.g. {@code xs:hexBinary} ({@code 0a} equals {@code 0A}), {@code xs:date} or
 *     {@code xs:QName}: then any string is valid.</li>
 *     <li>A type whose values are numbers, or strings where there is no JSON number ({@code INF} of {@code xs:float}
 *     and {@code xs:double}, {@code true} of a member {@code xs:boolean}), has the type {@code ["number", "string"]}
 *     instead of alternatives ({@code anyOf}), which forms render as a choice. Ajv in strict mode needs the option
 *     {@code allowUnionTypes} for it.</li>
 *     <li>xml2json writes values with their whitespace normalized by the {@code xs:whiteSpace} facet of their type,
 *     so enumerations, length facets and patterns check the value XML Schema checks. JSON which isn't written by
 *     xml2json can have values which aren't normalized: patterns of types which collapse whitespace allow whitespace
 *     around the value, as XML Schema does, enumerations and length facets don't.</li>
 *     <li>Default and fixed values of elements aren't taken into account: an empty element with one is valid, but its
 *     empty string fails an enumeration, a minimum length or a pattern of its type.</li>
 *     <li>The content of a nillable element isn't required, whether the element has {@code xsi:nil} or not.</li>
 *     <li>The array of an optional repeatable element can be empty, although xml2json doesn't write empty arrays:
 *     json2xml writes no element for it, as for a missing key, and a form leaves an empty array behind when its last
 *     item is removed.</li>
 *     <li>An element declared more than once in the content model with different types is rejected by both
 *     serializers, so its key allows no value.</li>
 * </ul>
 * <p>
 * Instances can be shared between threads.
 * </p>
 */
public final class JsonSchemaGenerator {

    /**
     * The JSON Schema dialect of the generated schemas.
     */
    public static final String SCHEMA_DIALECT = "https://json-schema.org/draft/2020-12/schema";

    /**
     * The keyword of the XML Schema annotations, see {@link #withXsdAnnotations(boolean)}.
     */
    public static final String XSD_KEYWORD = "x-xsd";

    private static final JsonNodeFactory FACTORY = JsonNodeFactory.instance;

    // the patterns of xs:Name and xs:NCName, as Xerces reports them
    private static final String NAME_PATTERN = "\\i\\c*";

    private static final String NCNAME_PATTERN = "[\\i-[:]][\\c-[:]]*";

    // the length of these types isn't counted in characters
    private static final Set<String> BINARY_TYPES = Set.of("hexBinary", "base64Binary");

    // the built-in types whose values XML Schema compares as text, after normalizing whitespace
    private static final Set<String> TEXT_TYPES = Set.of("string", "normalizedString", "token", "language", "Name",
        "NCName", "NMTOKEN", "ID", "IDREF", "ENTITY", "anyURI");

    // the order of the keywords of an object schema
    private static final List<String> KEYWORD_ORDER = List.of("type", "properties", "patternProperties", "required",
        "minProperties", "maxProperties", "additionalProperties");

    private final JsonModel model;

    private final SerializerStyle style;

    private final boolean xsdAnnotations;

    /**
     * Creates a generator with the default settings and style.
     *
     * @param xsd the XML schema
     */
    public JsonSchemaGenerator(Xsd xsd) {
        this(xsd, new SerializerSettings());
    }

    /**
     * Creates a generator with the default style.
     *
     * @param xsd      the XML schema
     * @param settings the settings of the serializer
     */
    public JsonSchemaGenerator(Xsd xsd, SerializerSettings settings) {
        this(xsd, settings, new SerializerStyle());
    }

    /**
     * Creates a generator.
     *
     * @param xsd      the XML schema
     * @param settings the settings of the serializer
     * @param style    the style of the serializer
     */
    public JsonSchemaGenerator(Xsd xsd, SerializerSettings settings, SerializerStyle style) {
        this(new JsonModel(xsd, settings), Objects.requireNonNull(style), false);
    }

    /**
     * Creates a generator for the JSON of a serializer: with its schema, settings and style, sharing its description
     * of the JSON. This guarantees that the JSON Schema describes the JSON of the serializer.
     *
     * @param serializer the serializer, usually the {@link Xml2JsonSerializer} whose output is described
     */
    public JsonSchemaGenerator(SerializerBase serializer) {
        this(serializer.model(), serializer.style(), false);
    }

    private JsonSchemaGenerator(JsonModel model, SerializerStyle style, boolean xsdAnnotations) {
        this.model = model;
        this.style = style;
        this.xsdAnnotations = xsdAnnotations;
    }

    /**
     * Returns a generator which annotates the schema of each element and attribute key with what it is in the XML
     * schema, under the keyword {@value #XSD_KEYWORD}. A client can select its components by them, e.g. a form
     * renderer for every element of a type: the names of the {@code $defs} aren't stable. Validators ignore unknown
     * keywords, Ajv in strict mode needs the keyword to be added.
     * <p>
     * The annotation is an object: {@code element} or {@code attribute} with the expanded name
     * ({@code {namespace}localName}), and {@code type} with the expanded name of a named type, e.g.
     * {@code {"element": "{http://www.loc.gov/mods/v3}name", "type": "{http://www.loc.gov/mods/v3}nameDefinition"}}.
     * The elements of mixed content converted to JSON aren't annotated.
     * </p>
     *
     * @param annotate whether to annotate the schema
     * @return a generator with the same schema, settings and style
     */
    public JsonSchemaGenerator withXsdAnnotations(boolean annotate) {
        return new JsonSchemaGenerator(model, style, annotate);
    }

    /**
     * Generates the JSON Schema of documents with any root element the XML schema declares.
     *
     * @return the JSON Schema
     */
    public ObjectNode generate() {
        return new Generation().generate(model.getRoots());
    }

    /**
     * Generates the JSON Schema of documents with the given root element.
     *
     * @param rootName the name of a global element
     * @return the JSON Schema
     * @throws IllegalArgumentException if the XML schema declares no such global element, or if it is abstract
     */
    public ObjectNode generate(XmlExpandedName rootName) {
        JsonRoot root = model.getRoot(rootName);
        if (root == null) {
            throw new IllegalArgumentException("No root element " + rootName + " in the schema");
        }
        return new Generation().generate(List.of(root));
    }

    private SerializerSettings settings() {
        return model.getSettings();
    }

    private SerializerStyle style() {
        return style;
    }

    /**
     * The object of an element: by its type, and whether its declaration is nillable. A nillable element can have
     * {@code xsi:nil}, and then has no content.
     */
    private record ObjectVariant(JsonType type, boolean nillable) {

        ObjectVariant(XsdElementDeclaration declaration, JsonModel model) {
            this(model.getType(declaration), declaration.isNillable());
        }

        String baseName() {
            String name = type().getLocalName();
            return nillable ? name + "-nillable" : name;
        }

    }

    /**
     * The state of one generated schema: the definitions, by name.
     */
    private final class Generation {

        private final ObjectNode defs = FACTORY.objectNode();

        private final Set<String> defNames = new HashSet<>();

        private final Map<ObjectVariant, String> objectDefs = new HashMap<>();

        private final Map<ObjectVariant, String> mixedDefs = new HashMap<>();

        private final Map<XsdSimpleTypeDefinition, String> valueDefs = new HashMap<>();

        // definitions to fill: filling a definition can add others, so recursion ends at the first reference
        private final Deque<Runnable> pending = new ArrayDeque<>();

        ObjectNode generate(List<JsonRoot> roots) {
            ObjectNode schema = FACTORY.objectNode();
            schema.put("$schema", SCHEMA_DIALECT);
            List<ObjectNode> rootSchemas = new ArrayList<>();
            for (JsonRoot root : roots) {
                ObjectNode rootObject = annotateElement(rootSchema(root.declaration()), root.declaration());
                if (settings().omitRootElement()) {
                    rootSchemas.add(rootObject);
                } else {
                    ObjectNode wrapper = objectSchema();
                    KeyedSchemas properties = new KeyedSchemas(style());
                    properties.add(root.key(), rootObject);
                    properties.writeTo(wrapper);
                    if (root.key().fixedKey() != null) {
                        wrapper.putArray("required").add(root.key().fixedKey());
                    } else {
                        wrapper.put("minProperties", 1);
                    }
                    wrapper.put("maxProperties", 1);
                    wrapper.put("additionalProperties", false);
                    rootSchemas.add(ordered(wrapper));
                }
            }
            while (!pending.isEmpty()) {
                pending.poll().run();
            }
            if (rootSchemas.size() == 1) {
                schema.setAll(rootSchemas.getFirst());
            } else {
                // every alternative is an object: a client which reads the type of the root finds it
                schema.put("type", "object");
                schema.putArray("anyOf").addAll(rootSchemas);
            }
            if (!defs.isEmpty()) {
                schema.set("$defs", defs);
            }
            return schema;
        }

        // DEFINITIONS

        private String objectDef(ObjectVariant variant) {
            return define(objectDefs, variant, variant::baseName, v -> objectSchema(v, false));
        }

        private String mixedDef(ObjectVariant variant) {
            return define(mixedDefs, variant, () -> variant.baseName() + "-mixed", this::mixedElementSchema);
        }

        private <K> String define(Map<K, String> names, K key, Supplier<String> baseName,
            Function<K, ObjectNode> builder) {
            String name = names.get(key);
            if (name != null) {
                return name;
            }
            name = uniqueName(baseName.get());
            names.put(key, name);
            ObjectNode def = defs.putObject(name);
            pending.add(() -> def.setAll(builder.apply(key)));
            return name;
        }

        private String uniqueName(String baseName) {
            String name = baseName;
            for (int i = 2; !defNames.add(name); i++) {
                name = baseName + "_" + i;
            }
            return name;
        }

        private static ObjectNode ref(String defName) {
            return FACTORY.objectNode().put("$ref", "#/$defs/" + defName);
        }

        // ELEMENTS

        /**
         * The root element is an object, which can have the schema location attributes. Nothing else uses this schema,
         * so it is inline.
         */
        private ObjectNode rootSchema(XsdElementDeclaration root) {
            return objectSchema(new ObjectVariant(root, model), true);
        }

        /**
         * The JSON object of an element.
         */
        private ObjectNode objectSchema(ObjectVariant variant, boolean root) {
            JsonType type = variant.type();
            ObjectNode schema = objectSchema();
            KeyedSchemas properties = new KeyedSchemas(style());
            List<String> required = new ArrayList<>();
            addAttributes(variant, properties, required);
            // a nil element has no content, so its content is only required if the element isn't nillable
            boolean contentRequired = !variant.nillable();
            if (root) {
                addXsiAttribute(properties, "schemaLocation", JsonPrimitive.STRING);
                addXsiAttribute(properties, "noNamespaceSchemaLocation", JsonPrimitive.STRING);
            }
            if (type.isMixed()) {
                if (settings().mixedContentHandling() == MixedContentHandling.JSON_CONVERSION) {
                    properties.add(JsonKey.local(style().mixedContentKey()), mixedContentSchema(type));
                    if (contentRequired) {
                        required.add(style().mixedContentKey());
                    }
                } else {
                    properties.add(JsonKey.local(style().mixedContentKey()), typeSchema("string"));
                }
            } else {
                if (type.getTextPrimitive() != null) {
                    properties.add(JsonKey.local(style().textKey()), valueSchema(type.getTextType()));
                }
                if (type.hasOrder()) {
                    ObjectNode order = typeSchema("array");
                    order.set("items", typeSchema("string"));
                    properties.add(JsonKey.local(style().orderKey()), order);
                }
                for (JsonChild child : type.getChildren()) {
                    boolean childRequired = contentRequired && child.required();
                    ObjectNode childSchema = childSchema(child, childRequired);
                    if (child.declaration() != null) {
                        annotateElement(childSchema, child.declaration());
                    }
                    properties.add(child.key(), childSchema);
                    if (childRequired && child.key().fixedKey() != null) {
                        required.add(child.key().fixedKey());
                    }
                }
            }
            properties.writeTo(schema);
            if (!required.isEmpty()) {
                ArrayNode requiredArray = schema.putArray("required");
                required.forEach(requiredArray::add);
            }
            closeObject(schema, type, type.hasAny() && !type.isMixed());
            return ordered(schema);
        }

        /**
         * The value of a child element: single or array, of one of its declarations. An array of an optional child
         * can be empty: json2xml writes no element for it, as for a missing key, and a form leaves it behind when its
         * last item is removed. An array of a required child has at least one item.
         *
         * @param required whether the child is required in the object
         */
        private ObjectNode childSchema(JsonChild child, boolean required) {
            if (child.declaration() == null) {
                return ambiguousSchema();
            }
            List<ObjectNode> values = new ArrayList<>();
            Set<ObjectVariant> variants = new HashSet<>();
            for (XsdElementDeclaration declaration : child.declarations()) {
                ObjectVariant variant = new ObjectVariant(declaration, model);
                if (variants.add(variant)) {
                    values.add(elementValueSchema(variant));
                }
            }
            if (child.nillable()) {
                // xsi:nil without other attributes
                values.add(typeSchema("null"));
            }
            ObjectNode value = anyOf(values);
            return switch (child.cardinality()) {
                case SINGLE -> value;
                case ARRAY -> arraySchema(value, required ? 1 : 0);
                case SINGLE_OR_ARRAY -> anyOf(List.of(value, arraySchema(value, 2)));
            };
        }

        /**
         * An element declared more than once in the content model with different types: both serializers reject it,
         * so no value is valid.
         */
        private static ObjectNode ambiguousSchema() {
            ObjectNode schema = FACTORY.objectNode();
            schema.put("description", "ambiguous: declared more than once with different types");
            schema.putObject("not");
            return schema;
        }

        /**
         * The value of an element: a plain value or an object, see {@link TextForm}.
         */
        private ObjectNode elementValueSchema(ObjectVariant variant) {
            JsonType type = variant.type();
            return switch (type.getTextForm()) {
                case VALUE -> plainValueSchema(type);
                case OBJECT -> ref(objectDef(variant));
                case VALUE_OR_OBJECT -> anyOf(List.of(plainValueSchema(type), ref(objectDef(variant))));
            };
        }

        private ObjectNode plainValueSchema(JsonType type) {
            if (type.getTextType() != null) {
                return valueSchema(type.getTextType());
            }
            // an empty element is an empty string, a mixed one its text
            return typeSchema("string");
        }

        /**
         * Annotates the schema of an element key, see {@link #withXsdAnnotations(boolean)}.
         */
        private ObjectNode annotateElement(ObjectNode schema, XsdElementDeclaration declaration) {
            return annotate(schema, "element", declaration.getName(), declaration.getTypeName());
        }

        /**
         * Annotates the schema of an attribute key, see {@link #withXsdAnnotations(boolean)}.
         */
        private ObjectNode annotateAttribute(ObjectNode schema, XsdAttributeDeclaration declaration) {
            XsdSimpleTypeDefinition type = declaration.getType();
            return annotate(schema, "attribute", declaration.getName(), type != null ? type.getName() : null);
        }

        private ObjectNode annotate(ObjectNode schema, String kind, XmlExpandedName name, XmlExpandedName type) {
            if (!xsdAnnotations) {
                return schema;
            }
            ObjectNode annotation = schema.putObject(XSD_KEYWORD);
            annotation.put(kind, name.toString());
            if (type != null) {
                annotation.put("type", type.toString());
            }
            return schema;
        }

        private void addAttributes(ObjectVariant variant, KeyedSchemas properties, List<String> required) {
            JsonType type = variant.type();
            for (JsonAttribute attribute : type.getAttributes()) {
                if (attribute.omitted()) {
                    continue;
                }
                ObjectNode value = attribute.declaration().getFixedValue() != null
                    ? constSchema(attribute.declaration().getType(), attribute.primitive(),
                        attribute.declaration().getFixedValue())
                    : valueSchema(attribute.declaration().getType());
                properties.addAttribute(attribute.key(), annotateAttribute(value, attribute.declaration()));
                if (attribute.required() && attribute.key().fixedKey() != null) {
                    required.add(style().attributePrefix() + attribute.key().fixedKey());
                }
            }
            if (variant.nillable()) {
                addXsiAttribute(properties, "nil", JsonPrimitive.BOOLEAN);
            }
        }

        /**
         * An attribute of XML Schema instance has the prefix of the document, it isn't declared in the schema.
         */
        private static void addXsiAttribute(KeyedSchemas properties, String localName, JsonPrimitive primitive) {
            properties.addAttribute(JsonKey.document(localName),
                primitiveSchema(primitive));
        }

        /**
         * Allows the keys every object can have and closes the object.
         */
        private void closeObject(ObjectNode schema, JsonType type, boolean open) {
            ObjectNode properties = (ObjectNode) schema.get("properties");
            ObjectNode patternProperties = (ObjectNode) schema.get("patternProperties");
            if (settings().namespaceDeclaration() == NamespaceDeclaration.ADD) {
                properties = properties != null ? properties : schema.putObject("properties");
                properties.set(style().xmlnsPrefix(), typeSchema("string"));
                patternProperties = patternProperties != null ? patternProperties
                    : schema.putObject("patternProperties");
                patternProperties.set("^" + escape(style().xmlnsPrefix() + ":"), typeSchema("string"));
            }
            if (type != null && type.hasAnyAttribute()) {
                patternProperties = patternProperties != null ? patternProperties
                    : schema.putObject("patternProperties");
                patternProperties.putObject("^" + escape(style().attributePrefix()));
            }
            if (!open) {
                schema.put("additionalProperties", false);
            }
        }

        // MIXED CONTENT

        /**
         * The mixed content of an element converted to JSON: texts and the objects of the child elements.
         */
        private ObjectNode mixedContentSchema(JsonType type) {
            List<ObjectNode> items = new ArrayList<>();
            items.add(typeSchema("string"));
            if (type.hasAny()) {
                items.add(typeSchema("object"));
            } else {
                for (JsonChild child : type.getChildren()) {
                    if (child.declaration() == null) {
                        // ambiguous: both serializers reject it, see ambiguousSchema()
                        continue;
                    }
                    Set<ObjectVariant> variants = new HashSet<>();
                    for (XsdElementDeclaration declaration : child.declarations()) {
                        ObjectVariant variant = new ObjectVariant(declaration, model);
                        if (variants.add(variant)) {
                            ObjectNode item = ref(mixedDef(variant));
                            ObjectNode name = item.putObject("properties").putObject(style().mixedContentElementNameKey());
                            if (child.key().fixedKey() != null) {
                                name.put("const", child.key().fixedKey());
                            } else {
                                name.put("pattern", keyPattern(child.key(), "", List.of()));
                            }
                            item.putArray("required").add(style().mixedContentElementNameKey());
                            items.add(item);
                        }
                    }
                }
            }
            return arraySchema(anyOf(items), 0);
        }

        /**
         * A child element in mixed content: its name, attributes and mixed content, whatever its type is.
         */
        private ObjectNode mixedElementSchema(ObjectVariant variant) {
            JsonType type = variant.type();
            ObjectNode schema = objectSchema();
            KeyedSchemas properties = new KeyedSchemas(style());
            List<String> required = new ArrayList<>();
            addAttributes(variant, properties, required);
            properties.add(JsonKey.local(style().mixedContentElementNameKey()), typeSchema("string"));
            properties.add(JsonKey.local(style().mixedContentKey()), mixedContentSchema(type));
            properties.writeTo(schema);
            required.add(style().mixedContentElementNameKey());
            required.add(style().mixedContentKey());
            ArrayNode requiredArray = schema.putArray("required");
            required.forEach(requiredArray::add);
            closeObject(schema, type, false);
            return ordered(schema);
        }

        // VALUES

        /**
         * The value of a text or an attribute, with the enumeration and the facets of its simple type. A named simple
         * type which isn't built-in gets a definition, and so does a built-in type with a pattern, e.g.
         * {@code xs:NCName}: its pattern is long.
         */
        private ObjectNode valueSchema(XsdSimpleTypeDefinition type) {
            if (type == null) {
                return FACTORY.objectNode();
            }
            if (type.getName() != null) {
                String name = valueDefs.get(type);
                if (name != null) {
                    return ref(name);
                }
                if (!type.isBuiltIn() || pattern(type) != null) {
                    name = uniqueName(type.getName().local());
                    valueDefs.put(type, name);
                    defs.set(name, inlineValueSchema(type));
                    return ref(name);
                }
            }
            return inlineValueSchema(type);
        }

        private ObjectNode inlineValueSchema(XsdSimpleTypeDefinition type) {
            JsonPrimitive primitive = Objects.requireNonNullElse(JsonPrimitive.of(type), JsonPrimitive.STRING);
            if (JsonPrimitive.isList(type)) {
                return listSchema(type, primitive);
            }
            boolean union = type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION;
            if (union && collapsedByOwnPattern(type)) {
                return typeSchema("string");
            }
            List<String> enumeration = type.getEnumeration();
            // strings match the values of the enumeration only if they are compared as text; the enumeration of a
            // union lists values of its members, which match the JSON values only if they are written as their own
            // JSON type
            if (!enumeration.isEmpty() && (primitive == JsonPrimitive.STRING ? comparedAsText(type)
                : !union || writtenAsOwnType(type, primitive))) {
                ArrayNode values = FACTORY.arrayNode();
                validValues(type).forEach(value -> values.add(primitive.toJson(value)));
                ObjectNode enumSchema = FACTORY.objectNode();
                enumSchema.set("enum", values);
                return enumSchema;
            }
            if (primitive == JsonPrimitive.NUMBER) {
                return numberSchema(type);
            }
            if (union) {
                return primitive == JsonPrimitive.STRING ? stringUnionSchema(type) : primitiveSchema(primitive);
            }
            ObjectNode schema = primitiveSchema(type, primitive);
            if (primitive == JsonPrimitive.STRING && !BINARY_TYPES.contains(JsonPrimitive.builtInName(type))) {
                String length = type.getFacet(Facet.LENGTH);
                putInteger(schema, "minLength", length != null ? length : type.getFacet(Facet.MIN_LENGTH));
                putInteger(schema, "maxLength", length != null ? length : type.getFacet(Facet.MAX_LENGTH));
            }
            String pattern = pattern(type);
            if (pattern != null) {
                schema.put("pattern", pattern);
            }
            return schema;
        }

        /**
         * @return true if the values of the type, and of each member of a union, are written as the JSON type of the
         * type, not as strings
         */
        private static boolean writtenAsOwnType(XsdSimpleTypeDefinition type, JsonPrimitive primitive) {
            if (type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION) {
                return type.getMemberTypes().stream().allMatch(member -> writtenAsOwnType(member, primitive));
            }
            return !JsonPrimitive.isList(type) && JsonPrimitive.of(type) == primitive;
        }

        /**
         * @return true if XML Schema compares the values of the type, and of each member of a union, as text (after
         * normalizing whitespace), like JSON Schema compares strings: not e.g. {@code xs:hexBinary}, whose
         * {@code 0A} equals {@code 0a}, or {@code xs:date}, whose {@code 2020-01-01Z} equals
         * {@code 2020-01-01+00:00}
         */
        private static boolean comparedAsText(XsdSimpleTypeDefinition type) {
            if (type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION) {
                return type.getMemberTypes().stream().allMatch(Generation::comparedAsText);
            }
            return !JsonPrimitive.isList(type) && TEXT_TYPES.contains(JsonPrimitive.builtInName(type));
        }

        /**
         * Returns whether the value of a union is checked with collapsed whitespace, but written with its whitespace:
         * Xerces collapses the content of an element whose type is a union with a pattern of its own before it checks
         * the pattern and the members (not the value of an attribute), xml2json normalizes it by the member type it
         * is valid for. Such a union whose members don't all collapse whitespace takes any string, otherwise valid
         * content with whitespace like {@code <date>\n  createdate\n</date>} would be rejected.
         *
         * @return true if the union has a pattern of its own and a member which doesn't collapse whitespace
         */
        private static boolean collapsedByOwnPattern(XsdSimpleTypeDefinition union) {
            return !union.getPatterns().isEmpty() && !collapses(union);
        }

        /**
         * @return true if the type, and each member of a union, collapses whitespace
         */
        private static boolean collapses(XsdSimpleTypeDefinition type) {
            if (type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION) {
                return type.getMemberTypes().stream().allMatch(Generation::collapses);
            }
            return type.getWhiteSpace() == XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE;
        }

        /**
         * The values of a type xml2json writes as numbers: an atomic type derived from {@code xs:decimal},
         * {@code xs:float} or {@code xs:double}, or a union of them and {@code xs:boolean}. A value which has no JSON
         * number stays a string: {@code INF}, {@code -INF} and {@code NaN} of a floating point type, {@code true} and
         * {@code false} of a member {@code xs:boolean} (its {@code 0} and {@code 1} are numbers).
         * <p>
         * The strings are checked by a pattern, which applies only to strings, next to the keywords of the numbers,
         * which apply only to numbers: forms render a schema with alternatives ({@code anyOf}) as a choice, if at all,
         * so there are alternatives only for a union of several ranges of numbers.
         * </p>
         */
        private ObjectNode numberSchema(XsdSimpleTypeDefinition type) {
            List<ObjectNode> ranges = new ArrayList<>();
            List<JsonNode> numbers = new ArrayList<>();
            Set<String> strings = new LinkedHashSet<>();
            collectNumberValues(type, ranges, numbers, strings);
            // a range without bounds takes in the others of its kind
            if (ranges.contains(typeSchema("number"))) {
                ranges.retainAll(List.of(typeSchema("number")));
                numbers.clear();
            } else if (ranges.contains(typeSchema("integer"))) {
                ranges.removeIf(range -> "integer".equals(range.get("type").asText())
                    && !range.equals(typeSchema("integer")));
            }
            List<ObjectNode> distinctRanges = ranges.stream().distinct().toList();
            numbers.removeIf(number -> distinctRanges.stream().anyMatch(range -> inRange(range, number)));
            if (distinctRanges.isEmpty()) {
                ObjectNode enumSchema = FACTORY.objectNode();
                ArrayNode values = enumSchema.putArray("enum");
                values.addAll(numbers);
                strings.forEach(values::add);
                return enumSchema;
            }
            String stringPattern = strings.isEmpty() ? null
                : "^" + XsdRegex.withSurroundingWhitespace(quoted(List.copyOf(strings))) + "$";
            if (distinctRanges.size() == 1 && numbers.isEmpty()) {
                ObjectNode range = distinctRanges.getFirst();
                if (stringPattern == null) {
                    return range.deepCopy();
                }
                ObjectNode schema = FACTORY.objectNode();
                schema.putArray("type").add(range.get("type").asText()).add("string");
                range.properties().stream().filter(entry -> !"type".equals(entry.getKey()))
                    .forEach(entry -> schema.set(entry.getKey(), entry.getValue()));
                schema.put("pattern", stringPattern);
                return schema;
            }
            List<ObjectNode> alternatives = new ArrayList<>(distinctRanges);
            if (!numbers.isEmpty()) {
                ObjectNode enumSchema = FACTORY.objectNode();
                enumSchema.putArray("enum").addAll(numbers);
                alternatives.add(enumSchema);
            }
            // the type next to the alternatives is for forms, which pick a control by it
            ObjectNode schema = typeSchema("number");
            if (stringPattern != null) {
                schema.putArray("type").add("number").add("string");
                alternatives.add(typeSchema("string").put("pattern", stringPattern));
            }
            schema.putArray("anyOf").addAll(alternatives);
            return schema;
        }

        private static boolean inRange(ObjectNode range, JsonNode number) {
            BigDecimal value = number.decimalValue();
            if ("integer".equals(range.get("type").asText()) && value.stripTrailingZeros().scale() > 0) {
                return false;
            }
            return bound(range, "minimum", value, comparison -> comparison <= 0)
                && bound(range, "maximum", value, comparison -> comparison >= 0)
                && bound(range, "exclusiveMinimum", value, comparison -> comparison < 0)
                && bound(range, "exclusiveMaximum", value, comparison -> comparison > 0);
        }

        /**
         * @return true if the range has no such bound or the comparison of the bound to the value meets it
         */
        private static boolean bound(ObjectNode range, String keyword, BigDecimal value, IntPredicate met) {
            JsonNode bound = range.get(keyword);
            return bound == null || met.test(bound.decimalValue().compareTo(value));
        }

        /**
         * Collects the values of a type whose values are written as numbers: ranges of numbers ({@code integer} or
         * {@code number} with their bounds), single numbers of enumerations and of {@code xs:boolean}, and strings.
         */
        private static void collectNumberValues(XsdSimpleTypeDefinition type, List<ObjectNode> ranges,
            List<JsonNode> numbers, Set<String> strings) {
            Consumer<JsonNode> value = json -> {
                if (!json.isNumber()) {
                    strings.add(json.asText());
                } else if (numbers.stream().noneMatch(number -> number.decimalValue().compareTo(json.decimalValue())
                    == 0)) {
                    numbers.add(json);
                }
            };
            if (type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION) {
                if (!type.getEnumeration().isEmpty() && writtenAsOwnType(type, JsonPrimitive.NUMBER)) {
                    validValues(type).forEach(valid -> value.accept(JsonPrimitive.NUMBER.toJson(valid)));
                } else {
                    type.getMemberTypes().forEach(member -> collectNumberValues(member, ranges, numbers, strings));
                }
                return;
            }
            if (JsonPrimitive.of(type) == JsonPrimitive.BOOLEAN) {
                // the lexical forms of xs:boolean which are valid for the type, e.g. not 0 and 1 for a pattern
                // true|false
                Stream.of("0", "1", "true", "false").filter(type::isValid)
                    .forEach(valid -> value.accept(JsonPrimitive.NUMBER.toJson(valid)));
                return;
            }
            if (!type.getEnumeration().isEmpty()) {
                validValues(type).forEach(valid -> value.accept(JsonPrimitive.NUMBER.toJson(valid)));
                return;
            }
            ObjectNode range = primitiveSchema(type, JsonPrimitive.NUMBER);
            putNumber(range, "minimum", type.getFacet(Facet.MIN_INCLUSIVE));
            putNumber(range, "maximum", type.getFacet(Facet.MAX_INCLUSIVE));
            putNumber(range, "exclusiveMinimum", type.getFacet(Facet.MIN_EXCLUSIVE));
            putNumber(range, "exclusiveMaximum", type.getFacet(Facet.MAX_EXCLUSIVE));
            ranges.add(range);
            if (JsonPrimitive.isFloatingPoint(type)) {
                // INF, -INF and NaN have no JSON number
                strings.addAll(List.of("INF", "-INF", "NaN"));
            }
        }

        /**
         * A union whose values are strings: a pattern with an alternative for each member (see
         * {@link #stringAlternative(XsdSimpleTypeDefinition)}), so a form checks it like any other string.
         */
        private static ObjectNode stringUnionSchema(XsdSimpleTypeDefinition type) {
            ObjectNode schema = typeSchema("string");
            stringAlternative(type).ifPresent(alternative -> schema.put("pattern", "^" + alternative + "$"));
            return schema;
        }

        /**
         * A regular expression of ECMAScript, not anchored, which matches the values of a type whose values are
         * written as strings, as a member of a union: its pattern, the values of its enumeration, or the alternatives
         * of its own members. A type whose values can't be checked so leaves the union without a pattern (it takes
         * any string), except for a pattern of the union itself: a list, a type whose values are numbers or booleans
         * of their own, a type without pattern or enumeration (e.g. {@code xs:string}, {@code xs:date}), with a
         * pattern which can't be translated or with a length facet, a type with an enumeration whose values aren't
         * compared as text (e.g. {@code xs:hexBinary}), a union with a pattern of its own whose members don't all
         * collapse whitespace (see {@link #collapsedByOwnPattern(XsdSimpleTypeDefinition)}).
         *
         * @return the regular expression, or empty if it would match any string
         */
        private static Optional<String> stringAlternative(XsdSimpleTypeDefinition type) {
            if (JsonPrimitive.isList(type) || JsonPrimitive.of(type) != JsonPrimitive.STRING) {
                return Optional.empty();
            }
            if (type.getVariety() == XsdSimpleTypeDefinition.Variety.UNION) {
                if (collapsedByOwnPattern(type)) {
                    return Optional.empty();
                }
                if (!type.getEnumeration().isEmpty() && comparedAsText(type)) {
                    return Optional.of(literals(validValues(type)));
                }
                Optional<String> own = XsdRegex.toEcmaScriptAlternative(type.getPatterns(), true);
                List<String> alternatives = new ArrayList<>();
                for (XsdSimpleTypeDefinition member : type.getMemberTypes()) {
                    Optional<String> alternative = stringAlternative(member);
                    if (alternative.isEmpty()) {
                        return own;
                    }
                    alternatives.add(alternative.get());
                }
                String members = "(?:" + String.join("|", alternatives) + ")";
                return Optional.of(own.map(pattern -> "(?=" + pattern + "$)").orElse("") + members);
            }
            if (!type.getEnumeration().isEmpty()) {
                return comparedAsText(type) ? Optional.of(literals(validValues(type))) : Optional.empty();
            }
            if (BINARY_TYPES.contains(JsonPrimitive.builtInName(type)) || type.getFacet(Facet.LENGTH) != null
                || type.getFacet(Facet.MIN_LENGTH) != null || type.getFacet(Facet.MAX_LENGTH) != null) {
                return Optional.empty();
            }
            return patternAlternative(type);
        }

        /**
         * @return a regular expression of ECMAScript, not anchored, which matches exactly the values; none for no
         * values
         */
        private static String literals(List<String> values) {
            if (values.isEmpty()) {
                return "(?!)";
            }
            return "(?:" + quoted(values) + ")";
        }

        /**
         * @return the alternatives of the values in a regular expression of ECMAScript, not grouped
         */
        private static String quoted(List<String> values) {
            return String.join("|", values.stream().map(XsdRegex::quote).toList());
        }

        /**
         * The values of the enumeration of a type which are valid for the type, with their whitespace normalized as
         * xml2json writes them: an inherited enumeration can have values which fail a pattern or a length facet the
         * type adds, and Xerces keeps the whitespace of the values of some enumerations, e.g. of a union with an
         * {@code xs:anyURI} member ({@code a  b}). The value as written is checked: Xerces rejects the normalized one.
         */
        private static List<String> validValues(XsdSimpleTypeDefinition type) {
            return type.getEnumeration().stream().filter(type::isValid).map(type::normalize).distinct().toList();
        }

        /**
         * The patterns of an atomic type whose values are strings, translated into one regular expression of
         * ECMAScript, see {@link XsdRegex}. Lists and unions get none: the pattern of a list is for the whole list,
         * which is an array in JSON, and a union is checked by the alternatives of its members, see
         * {@link #stringUnionSchema(XsdSimpleTypeDefinition)}. A type which collapses whitespace allows whitespace
         * around the value, as XML Schema does.
         *
         * @return the pattern, or null if the type has none or none could be translated
         */
        private static String pattern(XsdSimpleTypeDefinition type) {
            if (type.getVariety() != XsdSimpleTypeDefinition.Variety.ATOMIC || JsonPrimitive.isList(type)
                || JsonPrimitive.of(type) != JsonPrimitive.STRING || !type.getEnumeration().isEmpty()) {
                return null;
            }
            return patternAlternative(type).map(alternative -> "^" + alternative + "$").orElse(null);
        }

        /**
         * The patterns of a type, see {@link #pattern(XsdSimpleTypeDefinition)}, not anchored.
         */
        private static Optional<String> patternAlternative(XsdSimpleTypeDefinition type) {
            List<String> patterns = new ArrayList<>(type.getPatterns());
            if (patterns.contains(NCNAME_PATTERN)) {
                // implied, and as long
                patterns.remove(NAME_PATTERN);
            }
            boolean collapse = type.getWhiteSpace() == XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE;
            return XsdRegex.toEcmaScriptAlternative(patterns, collapse);
        }

        /**
         * A list is an array of its items. The length facets count the items, an enumeration lists whole lists.
         */
        private ObjectNode listSchema(XsdSimpleTypeDefinition type, JsonPrimitive primitive) {
            List<String> enumeration = type.getEnumeration();
            if (!enumeration.isEmpty()) {
                ArrayNode values = FACTORY.arrayNode();
                validValues(type).forEach(value -> values.add(primitive.toJsonList(value)));
                ObjectNode enumSchema = FACTORY.objectNode();
                enumSchema.set("enum", values);
                return enumSchema;
            }
            ObjectNode schema = typeSchema("array");
            schema.set("items", valueSchema(type.getItemType()));
            String length = type.getFacet(Facet.LENGTH);
            putInteger(schema, "minItems", length != null ? length : type.getFacet(Facet.MIN_LENGTH));
            putInteger(schema, "maxItems", length != null ? length : type.getFacet(Facet.MAX_LENGTH));
            return schema;
        }

        private static ObjectNode constSchema(XsdSimpleTypeDefinition type, JsonPrimitive primitive, String value) {
            ObjectNode schema = FACTORY.objectNode();
            schema.set("const", JsonPrimitive.isList(type) ? primitive.toJsonList(value) : primitive.toJson(value));
            return schema;
        }

        private static ObjectNode primitiveSchema(XsdSimpleTypeDefinition type, JsonPrimitive primitive) {
            if (primitive == JsonPrimitive.NUMBER && JsonPrimitive.isInteger(type)) {
                return typeSchema("integer");
            }
            return primitiveSchema(primitive);
        }

        private static ObjectNode primitiveSchema(JsonPrimitive primitive) {
            if (primitive == null) {
                return typeSchema("string");
            }
            return switch (primitive) {
                case BOOLEAN -> typeSchema("boolean");
                case NUMBER -> typeSchema("number");
                case STRING -> typeSchema("string");
            };
        }

        private static void putNumber(ObjectNode schema, String keyword, String value) {
            if (value == null) {
                return;
            }
            try {
                schema.put(keyword, new BigDecimal(value));
            } catch (NumberFormatException notANumber) {
                // INF, NaN: no bound
            }
        }

        private static void putInteger(ObjectNode schema, String keyword, String value) {
            if (value != null) {
                schema.put(keyword, Integer.parseInt(value));
            }
        }

        // HELPERS

        private static ObjectNode objectSchema() {
            return typeSchema("object");
        }

        /**
         * @return the object schema with its keywords in a fixed order
         */
        private static ObjectNode ordered(ObjectNode schema) {
            ObjectNode ordered = FACTORY.objectNode();
            KEYWORD_ORDER.stream().filter(schema::has).forEach(keyword -> ordered.set(keyword, schema.get(keyword)));
            schema.properties().forEach(entry -> {
                if (!ordered.has(entry.getKey())) {
                    ordered.set(entry.getKey(), entry.getValue());
                }
            });
            return ordered;
        }

        private static ObjectNode typeSchema(String type) {
            return FACTORY.objectNode().put("type", type);
        }

        private static ObjectNode arraySchema(ObjectNode items, int minItems) {
            ObjectNode array = typeSchema("array");
            array.set("items", items);
            if (minItems > 0) {
                array.put("minItems", minItems);
            }
            return array;
        }

        private static ObjectNode anyOf(List<ObjectNode> schemas) {
            List<ObjectNode> distinct = new ArrayList<>();
            for (ObjectNode schema : schemas) {
                // a nested anyOf is flattened
                List<ObjectNode> alternatives = new ArrayList<>();
                if (schema.size() == 1 && schema.has("anyOf")) {
                    schema.get("anyOf").forEach(alternative -> alternatives.add((ObjectNode) alternative));
                } else {
                    alternatives.add(schema);
                }
                alternatives.stream().filter(alternative -> !distinct.contains(alternative)).forEach(distinct::add);
            }
            if (distinct.size() == 1) {
                return distinct.getFirst();
            }
            ObjectNode anyOf = FACTORY.objectNode();
            anyOf.putArray("anyOf").addAll(distinct);
            return anyOf;
        }

    }

    /**
     * The properties of a JSON object, attributes and others. A key which depends on the document can be the same as
     * another key (e.g. {@code sn1:sameName} as well as {@code sameName}), so the schema of each key allows the values
     * of all keys it can be the same as.
     */
    private static final class KeyedSchemas {

        private final SerializerStyle style;

        private final List<Map.Entry<JsonKey, ObjectNode>> attributes = new ArrayList<>();

        private final List<Map.Entry<JsonKey, ObjectNode>> others = new ArrayList<>();

        KeyedSchemas(SerializerStyle style) {
            this.style = style;
        }

        void addAttribute(JsonKey key, ObjectNode schema) {
            attributes.add(Map.entry(key, schema));
        }

        void add(JsonKey key, ObjectNode schema) {
            others.add(Map.entry(key, schema));
        }

        /**
         * Like json2xml, a key starting with the xmlns prefix is a namespace declaration, otherwise a key starting with
         * the attribute prefix is an attribute: the pattern of a key excludes the keys of the kinds before it.
         */
        void writeTo(ObjectNode schema) {
            write(schema, attributes, style.attributePrefix(), List.of(style.xmlnsPrefix()));
            write(schema, others, "", List.of(style.xmlnsPrefix(), style.attributePrefix()));
        }

        private static void write(ObjectNode schema, List<Map.Entry<JsonKey, ObjectNode>> keys, String keyPrefix,
            List<String> excludedPrefixes) {
            for (Map.Entry<JsonKey, ObjectNode> entry : keys) {
                JsonKey key = entry.getKey();
                ObjectNode value = Generation.anyOf(keys.stream()
                    .filter(other -> overlap(key, other.getKey()))
                    .map(Map.Entry::getValue)
                    .toList());
                if (key.fixedKey() != null) {
                    put(schema, "properties", keyPrefix + key.fixedKey(), value);
                } else {
                    put(schema, "patternProperties", keyPattern(key, keyPrefix, excludedPrefixes), value);
                    String schemaKey = schemaKey(key);
                    if (schemaKey != null) {
                        put(schema, "properties", keyPrefix + schemaKey, Generation.anyOf(keys.stream()
                            .filter(other -> other.getKey().matches(schemaKey))
                            .map(Map.Entry::getValue)
                            .toList()));
                    }
                }
            }
        }

        /**
         * A key with a prefix of the schema is written with the first prefix the schema documents bind to its
         * namespace, unless the document uses another one (see {@link JsonKey.PrefixRule#SCHEMA}). A form, which
         * writes the key without a document, uses that prefix: as a property, the key can be addressed, e.g. by the
         * scope of a UI schema.
         *
         * @return the key with the first prefix of the schema, or null if the key isn't prefixed by the schema
         */
        private static String schemaKey(JsonKey key) {
            if (key.prefixRule() != JsonKey.PrefixRule.SCHEMA || key.prefixes().isEmpty()) {
                return null;
            }
            return key.prefixes().getFirst() + ":" + key.localName();
        }

        /**
         * @return true if a JSON key can match both keys
         */
        private static boolean overlap(JsonKey a, JsonKey b) {
            if (!a.localName().equals(b.localName())) {
                return false;
            }
            if (a.fixedKey() != null && b.fixedKey() != null) {
                return a.fixedKey().equals(b.fixedKey());
            }
            if (a.fixedKey() != null) {
                return b.matches(a.fixedKey());
            }
            if (b.fixedKey() != null) {
                return a.matches(b.fixedKey());
            }
            // both depend on the document: both match a prefixed key
            return true;
        }

        private static void put(ObjectNode schema, String keyword, String key, ObjectNode value) {
            ObjectNode container = schema.has(keyword) ? (ObjectNode) schema.get(keyword) : schema.putObject(keyword);
            JsonNode existing = container.get(key);
            container.set(key, existing == null ? value
                : Generation.anyOf(List.of((ObjectNode) existing, value)));
        }

    }

    /**
     * @param keyPrefix        the prefix of the JSON key, e.g. the attribute prefix
     * @param excludedPrefixes the beginnings of keys of other kinds, which the pattern doesn't match: the prefix of the
     *                         document could otherwise be taken for them (e.g. {@code @xlink:role} for an element key
     *                         {@code mods:role})
     * @return the regular expression (ECMA 262) of the keys matching a key with the prefix of the document
     */
    private static String keyPattern(JsonKey key, String keyPrefix, List<String> excludedPrefixes) {
        String prefix = switch (key.prefixRule()) {
            case NONE -> "";
            case FIXED -> escape(key.prefixes().getFirst() + ":");
            // SCHEMA falls back to the prefix of the document
            case DOCUMENT, SCHEMA -> "[^:]+:";
            case DOCUMENT_OR_NONE -> "(?:[^:]+:)?";
        };
        List<String> excluded = excludedPrefixes.stream()
            .filter(excludedPrefix -> !excludedPrefix.isEmpty())
            .map(JsonSchemaGenerator::escape)
            .toList();
        String exclusion = excluded.isEmpty() ? "" : "(?!" + String.join("|", excluded) + ")";
        return "^" + exclusion + escape(keyPrefix) + prefix + escape(key.localName()) + "$";
    }

    /**
     * Escapes the characters with a meaning in regular expressions (ECMA 262).
     */
    private static String escape(String text) {
        StringBuilder escaped = new StringBuilder();
        for (char c : text.toCharArray()) {
            if ("\\^$.|?*+()[]{}/".indexOf(c) >= 0) {
                escaped.append('\\');
            }
            escaped.append(c);
        }
        return escaped.toString();
    }

}
