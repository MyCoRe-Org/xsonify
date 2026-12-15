package org.mycore.xsonify.serialize.internal.model;

import java.util.List;
import java.util.Objects;

import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.XsdElementDeclaration;

/**
 * A child element of a {@link JsonType}: a property of the JSON object.
 *
 * @param name         the expanded name of the child element
 * @param key          the JSON key
 * @param declarations the declarations of the child element in the content model, without abstract ones; usually
 *                     one, several if the content model declares the same name more than once
 * @param declaration  the declaration the serializers use: the first one, if all declarations have the same type;
 *                     null if their types differ, then the element is ambiguous
 * @param cardinality  whether the value is a single value, an array, or depends on the document
 * @param required     true if the key is present in every JSON object of a valid document
 * @param nillable     true if one of the declarations is nillable: then the value can be {@code null}, an element
 *                     with {@code xsi:nil} and no other attribute
 */
public record JsonChild(XmlExpandedName name, JsonKey key, List<XsdElementDeclaration> declarations,
    XsdElementDeclaration declaration, Cardinality cardinality, boolean required, boolean nillable) {

    /**
     * Whether the value of a child is a single value or an array.
     */
    public enum Cardinality {
        /**
         * A single value: an object, or a plain value (see {@link JsonType.TextForm}).
         */
        SINGLE,
        /**
         * An array, also for a single element.
         */
        ARRAY,
        /**
         * A single value if the element occurs once, an array if it occurs more than once.
         */
        SINGLE_OR_ARRAY
    }

    /**
     * Creates a child.
     */
    public JsonChild {
        Objects.requireNonNull(name);
        Objects.requireNonNull(key);
        declarations = List.copyOf(declarations);
        Objects.requireNonNull(cardinality);
        if (declarations.isEmpty()) {
            throw new IllegalArgumentException("A child needs at least one declaration: " + name);
        }
        if (declaration != null && declaration != declarations.getFirst()) {
            throw new IllegalArgumentException("The declaration of a child is its first one: " + name);
        }
    }

}
