package org.mycore.xsonify.serialize.internal.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import org.jdom2.Namespace;
import org.mycore.xsonify.xml.XmlContents;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

/**
 * The JSON type of a value of a simple type: string, number or boolean.
 * <p>
 * Built-in types are mapped directly: {@code xs:boolean} to boolean, the decimal, float and integer types to number,
 * all others to string. A derived type has the primitive of the type it is derived from, a list type the primitive of
 * its items, a union the "widest" primitive of its members (string before number before boolean). A union with a
 * list member is a string. The value of a list type is a JSON array of its items, see
 * {@link #isList(XsdSimpleTypeDefinition)}.
 * </p>
 * <p>
 * The conversion of a text to a JSON value, {@link #toJson(String)} and {@link #toJsonList(String)}, is the one of
 * xml2json. The JSON Schema generator uses it too, so the values of enumerations and fixed values match the JSON
 * xml2json writes.
 * </p>
 */
public enum JsonPrimitive {

    // the constants are declared from narrowest to widest: the type of a union depends on it, see widest()

    /**
     * A JSON boolean.
     */
    BOOLEAN,

    /**
     * A JSON number.
     */
    NUMBER,

    /**
     * A JSON string.
     */
    STRING;

    private static final Set<String> INTEGERS = Set.of("integer", "int", "long", "short", "byte",
        "nonPositiveInteger", "nonNegativeInteger", "positiveInteger", "negativeInteger", "unsignedByte",
        "unsignedInt", "unsignedLong", "unsignedShort");

    private static final Set<String> FLOATING_POINTS = Set.of("float", "double");

    private static final String DECIMAL = "decimal";

    private static final JsonNodeFactory FACTORY = JsonNodeFactory.instance;

    private static final String XML_URI = Namespace.XML_NAMESPACE.getURI();

    private static final Map<XmlExpandedName, JsonPrimitive> BUILT_IN_ATTRIBUTES = Map.of(
        new XmlExpandedName("lang", XML_URI), STRING,
        new XmlExpandedName("space", XML_URI), STRING,
        new XmlExpandedName("base", XML_URI), STRING,
        new XmlExpandedName("id", XML_URI), STRING,
        new XmlExpandedName("type", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), STRING,
        new XmlExpandedName("nil", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), BOOLEAN,
        new XmlExpandedName("schemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), STRING,
        new XmlExpandedName("noNamespaceSchemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), STRING);

    /**
     * Returns the JSON primitive type of the values of a simple type.
     *
     * @param type the simple type
     * @return the JSON primitive type, or null if the type is null
     */
    public static JsonPrimitive of(XsdSimpleTypeDefinition type) {
        if (type == null) {
            return null;
        }
        if (type.isBuiltIn()) {
            String name = type.getName().local();
            if ("boolean".equals(name)) {
                return BOOLEAN;
            }
            return isNumber(name) ? NUMBER : STRING;
        }
        return switch (type.getVariety()) {
            case ATOMIC -> of(type.getBaseType());
            case LIST -> of(type.getItemType());
            case UNION -> type.getMemberTypes().stream().anyMatch(JsonPrimitive::isList) ? STRING
                : type.getMemberTypes().stream().map(JsonPrimitive::of).reduce(null, JsonPrimitive::widest);
        };
    }

    /**
     * Returns the JSON primitive type of the attributes the XML specifications define themselves, like
     * {@code xml:lang} or {@code xsi:nil}. They are known without schema.
     *
     * @param attributeName the name of the attribute
     * @return the JSON primitive type, or null if it is no such attribute
     */
    public static JsonPrimitive ofBuiltInAttribute(XmlExpandedName attributeName) {
        return BUILT_IN_ATTRIBUTES.get(attributeName);
    }

    /**
     * Returns whether the values of a simple type are lists, like {@code xs:NMTOKENS} or a type defined with
     * {@code xs:list}. A list is a JSON array of its items, each with the primitive type of
     * {@link #of(XsdSimpleTypeDefinition)}.
     *
     * @param type the simple type, can be null
     * @return true if the type is a list type
     */
    public static boolean isList(XsdSimpleTypeDefinition type) {
        return type != null && type.getVariety() == XsdSimpleTypeDefinition.Variety.LIST;
    }

    /**
     * Returns whether the values of a simple type are integers: it is atomic and derived from {@code xs:integer}.
     *
     * @param type the simple type, can be null
     * @return true if the values are integers
     */
    public static boolean isInteger(XsdSimpleTypeDefinition type) {
        return isAtomic(type) && INTEGERS.contains(builtInName(type));
    }

    /**
     * Returns whether the values of a simple type are floating point numbers: it is atomic and derived from
     * {@code xs:float} or {@code xs:double}. Their values {@code INF}, {@code -INF} and {@code NaN} have no JSON
     * number, xml2json writes them as strings.
     *
     * @param type the simple type, can be null
     * @return true if the values are floating point numbers
     */
    public static boolean isFloatingPoint(XsdSimpleTypeDefinition type) {
        return isAtomic(type) && FLOATING_POINTS.contains(builtInName(type));
    }

    /**
     * Returns the name of the built-in type an atomic type is derived from.
     *
     * @param type the simple type, can be null
     * @return the local name of the built-in type in the XML Schema namespace, or null if there is none
     */
    public static String builtInName(XsdSimpleTypeDefinition type) {
        XsdSimpleTypeDefinition current = type;
        while (current != null && !current.isBuiltIn()) {
            current = current.getBaseType();
        }
        if (current == null || current.getName() == null
            || !XsdSimpleTypeDefinition.XML_SCHEMA_NAMESPACE.equals(current.getName().uri())) {
            return null;
        }
        return current.getName().local();
    }

    /**
     * Converts a text to a JSON value of this type. The text is parsed after its whitespace is collapsed;
     * {@code xs:boolean} accepts {@code true}, {@code false}, {@code 1} and {@code 0}. A text which has no lossless
     * JSON value of this type, e.g. the {@code xs:double} values {@code INF}, {@code -INF} and {@code NaN}, or a
     * text which doesn't match the type at all, is kept as a JSON string, unchanged.
     *
     * @param text the text of an element or the value of an attribute
     * @return the JSON value
     */
    public JsonNode toJson(String text) {
        if (this == STRING) {
            return FACTORY.textNode(text);
        }
        String normalized = XmlContents.normalize(text);
        if (this == BOOLEAN) {
            return switch (normalized) {
                case "true", "1" -> FACTORY.booleanNode(true);
                case "false", "0" -> FACTORY.booleanNode(false);
                default -> FACTORY.textNode(text);
            };
        }
        try {
            return FACTORY.numberNode(new BigDecimal(normalized));
        } catch (NumberFormatException notANumber) {
            return FACTORY.textNode(text);
        }
    }

    /**
     * Converts the text of a list type to a JSON array of its items, each converted with {@link #toJson(String)}.
     *
     * @param text the text of an element or the value of an attribute
     * @return the JSON array, empty if the text is empty or whitespace only
     */
    public ArrayNode toJsonList(String text) {
        ArrayNode array = FACTORY.arrayNode();
        String normalized = XmlContents.normalize(text);
        if (!normalized.isEmpty()) {
            for (String item : normalized.split(" ")) {
                array.add(toJson(item));
            }
        }
        return array;
    }

    private static boolean isNumber(String builtInName) {
        return DECIMAL.equals(builtInName) || INTEGERS.contains(builtInName) || FLOATING_POINTS.contains(builtInName);
    }

    private static boolean isAtomic(XsdSimpleTypeDefinition type) {
        return type != null && type.getVariety() == XsdSimpleTypeDefinition.Variety.ATOMIC;
    }

    /**
     * The wider of two primitives, by the order of declaration: a value of the narrower one can be written as the
     * wider one, but not the other way round.
     */
    private static JsonPrimitive widest(JsonPrimitive p1, JsonPrimitive p2) {
        if (p1 == null) {
            return p2;
        }
        if (p2 == null) {
            return p1;
        }
        return p1.compareTo(p2) >= 0 ? p1 : p2;
    }

}
