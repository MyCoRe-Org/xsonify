package org.mycore.xsonify.serialize.internal.model;

import java.util.Objects;

import org.mycore.xsonify.xsd.XsdElementDeclaration;

/**
 * An element which can be the root of a document: a global element declaration which isn't abstract. The root is
 * always written as a JSON object, also if its type would be a plain value as a child.
 *
 * @param declaration the global element declaration
 * @param key         the key of the wrapper object, if the settings keep the root element
 */
public record JsonRoot(XsdElementDeclaration declaration, JsonKey key) {

    /**
     * Creates a root.
     */
    public JsonRoot {
        Objects.requireNonNull(declaration);
        Objects.requireNonNull(key);
    }

}
