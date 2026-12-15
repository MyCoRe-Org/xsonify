package org.mycore.xsonify.serialize.internal.model;

import java.util.Objects;

import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;

/**
 * An attribute of a {@link JsonType}: a property of the JSON object.
 *
 * @param declaration the attribute declaration, as used by the type
 * @param key         the JSON key, without the attribute prefix of the style
 * @param primitive   the JSON type of the value
 * @param omitted     true if the attribute never appears in the JSON: its value is fixed and the settings omit
 *                    fixed attributes
 * @param required    true if the key is present in every JSON object of a valid document; never for an omitted
 *                    attribute
 */
public record JsonAttribute(XsdAttributeDeclaration declaration, JsonKey key, JsonPrimitive primitive,
    boolean omitted, boolean required) {

    /**
     * Creates an attribute.
     */
    public JsonAttribute {
        Objects.requireNonNull(declaration);
        Objects.requireNonNull(key);
        Objects.requireNonNull(primitive);
        if (omitted && required) {
            throw new IllegalArgumentException("An omitted attribute can't be required: " + declaration);
        }
    }

    /**
     * @return the expanded name of the attribute
     */
    public XmlExpandedName name() {
        return declaration.getName();
    }

}
