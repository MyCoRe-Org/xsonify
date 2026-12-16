package org.mycore.xsonify.xsd;

import java.util.List;
import java.util.Objects;

import org.jdom2.Attribute;
import org.jdom2.Element;

/**
 * An error {@link XsdValidator} found in a document: the error of Xerces with the node it belongs to.
 *
 * @param code      the code of the error in Xerces, e.g. {@code cvc-pattern-valid}: the number of the rule of XML
 *                  Schema which is violated; a client can translate it into its own message
 * @param arguments the arguments of the message, e.g. the value and the pattern; their order depends on the code
 * @param message   the message of Xerces in English
 * @param element   the element the error belongs to: the invalid element, the element with the invalid text or
 *                  attribute, or the element whose content is incomplete
 * @param attribute the invalid attribute, or null if the error doesn't belong to an attribute of the document (also
 *                  if a required attribute is missing: the target is then {@link Target#ELEMENT})
 * @param target    the part of the element the error belongs to
 */
public record XsdValidationError(String code, List<String> arguments, String message, Element element,
    Attribute attribute, Target target) {

    /**
     * The part of an element an error belongs to.
     */
    public enum Target {
        /**
         * The element itself: it isn't allowed where it is, its children are incomplete, a required attribute is
         * missing, ...
         */
        ELEMENT,
        /**
         * The text of the element, e.g. it fails a pattern of the type.
         */
        TEXT,
        /**
         * An attribute of the element: {@link #attribute()}.
         */
        ATTRIBUTE
    }

    public XsdValidationError {
        Objects.requireNonNull(code);
        arguments = List.copyOf(arguments);
        Objects.requireNonNull(message);
        Objects.requireNonNull(element);
        Objects.requireNonNull(target);
        if ((target == Target.ATTRIBUTE) != (attribute != null)) {
            throw new IllegalArgumentException("An attribute is required for the target ATTRIBUTE, and only then");
        }
    }

}
