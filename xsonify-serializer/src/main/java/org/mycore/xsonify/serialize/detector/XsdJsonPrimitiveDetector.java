package org.mycore.xsonify.serialize.detector;

import java.util.Map;
import java.util.Set;

import org.jdom2.Namespace;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;

/**
 * Detector responsible for identifying the JSON primitive type (string, number, or boolean)
 * based on the XML Schema Definition (XSD).
 *
 * <p>
 * The type of an element is the type of its text content (its simple type, or the simple content of its complex
 * type), the type of an attribute is its simple type. Built-in types are mapped directly: {@code xs:boolean} to
 * boolean, the decimal, float and integer types to number, all others to string. A derived type has the primitive
 * of the type it is derived from, a list type the primitive of its items, a union the "widest" primitive of its
 * members (string before number before boolean).
 * </p>
 */
public final class XsdJsonPrimitiveDetector {

    /**
     * Enum representing the JSON primitive types: BOOLEAN, NUMBER, and STRING.
     */
    public enum JsonPrimitive {
        BOOLEAN, NUMBER, STRING
    }

    private static final Set<String> NUMBERS = Set.of("decimal", "float", "double", "integer", "int", "long",
        "short", "byte", "nonPositiveInteger", "nonNegativeInteger", "positiveInteger", "negativeInteger",
        "unsignedByte", "unsignedInt", "unsignedLong", "unsignedShort");

    private static final String BOOLEAN = "boolean";

    private static final String XML_URI = Namespace.XML_NAMESPACE.getURI();

    private static final Map<XmlExpandedName, JsonPrimitive> BUILT_IN_ATTRIBUTES = Map.of(
        new XmlExpandedName("lang", XML_URI), JsonPrimitive.STRING,
        new XmlExpandedName("space", XML_URI), JsonPrimitive.STRING,
        new XmlExpandedName("base", XML_URI), JsonPrimitive.STRING,
        new XmlExpandedName("id", XML_URI), JsonPrimitive.STRING,
        new XmlExpandedName("type", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), JsonPrimitive.STRING,
        new XmlExpandedName("nil", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), JsonPrimitive.BOOLEAN,
        new XmlExpandedName("schemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), JsonPrimitive.STRING,
        new XmlExpandedName("noNamespaceSchemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI), JsonPrimitive.STRING);

    private XsdJsonPrimitiveDetector() {
    }

    /**
     * Returns the JSON primitive type of the text content of an element.
     *
     * @param element the element declaration
     * @return the JSON primitive type, or null if the element has no text content (element-only, mixed or empty)
     */
    public static JsonPrimitive detect(XsdElementDeclaration element) {
        return detect(element.getSimpleContentType());
    }

    /**
     * Returns the JSON primitive type of an attribute.
     *
     * @param attribute the attribute declaration
     * @return the JSON primitive type
     */
    public static JsonPrimitive detect(XsdAttributeDeclaration attribute) {
        return detect(attribute.getType());
    }

    /**
     * Returns the JSON primitive type of the attributes the XML specifications define themselves, like
     * {@code xml:lang} or {@code xsi:nil}. They are known without schema.
     *
     * @param attributeName the name of the attribute
     * @return the JSON primitive type, or null if it is no such attribute
     */
    public static JsonPrimitive detectBuiltInAttribute(XmlExpandedName attributeName) {
        return BUILT_IN_ATTRIBUTES.get(attributeName);
    }

    private static JsonPrimitive detect(XsdSimpleTypeDefinition type) {
        if (type == null) {
            return null;
        }
        if (type.isBuiltIn()) {
            String name = type.getName().local();
            if (BOOLEAN.equals(name)) {
                return JsonPrimitive.BOOLEAN;
            }
            return NUMBERS.contains(name) ? JsonPrimitive.NUMBER : JsonPrimitive.STRING;
        }
        return switch (type.getVariety()) {
            case ATOMIC -> detect(type.getBaseType());
            case LIST -> detect(type.getItemType());
            case UNION -> type.getMemberTypes().stream()
                .map(XsdJsonPrimitiveDetector::detect)
                .reduce(null, XsdJsonPrimitiveDetector::max);
        };
    }

    /**
     * Determines the higher precedence JSON primitive type between two provided primitives.
     */
    private static JsonPrimitive max(JsonPrimitive p1, JsonPrimitive p2) {
        if (p1 == null) {
            return p2;
        }
        if (p2 == null) {
            return p1;
        }
        return p1.compareTo(p2) >= 0 ? p1 : p2;
    }

}
