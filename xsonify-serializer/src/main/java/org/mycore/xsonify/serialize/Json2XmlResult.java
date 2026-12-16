package org.mycore.xsonify.serialize;

import java.util.IdentityHashMap;
import java.util.Map;

import org.jdom2.Attribute;
import org.jdom2.Document;
import org.jdom2.Element;
import org.mycore.xsonify.xsd.XsdValidationError;

/**
 * The document {@link Json2XmlSerializer#serializeWithSources} writes, with the places in the JSON its nodes come
 * from: JSON Pointers (RFC 6901), e.g. {@code /titleInfo/0/title}. A client which sent the JSON can then show an
 * error of the document, e.g. of {@link org.mycore.xsonify.xsd.XsdValidator}, at the field it belongs to.
 * <p>
 * Nodes json2xml writes without a value of their own get the pointer of the nearest value: a fixed attribute it
 * restores ({@link SerializerSettings.FixedAttributeHandling#OMIT_IN_JSON}) the pointer of its element, the elements
 * of mixed content written as a string ({@link SerializerSettings.MixedContentHandling#UTF_8_ENCODING}) the pointer
 * of the string.
 * </p>
 */
public final class Json2XmlResult {

    private final Document document;

    private final Map<Element, String> elements;

    private final Map<Element, String> texts;

    private final Map<Attribute, String> attributes;

    Json2XmlResult(Document document, IdentityHashMap<Element, String> elements,
        IdentityHashMap<Element, String> texts, IdentityHashMap<Attribute, String> attributes) {
        this.document = document;
        this.elements = elements;
        this.texts = texts;
        this.attributes = attributes;
    }

    /**
     * @return the document
     */
    public Document document() {
        return document;
    }

    /**
     * Returns the pointer of the value an element comes from: the object, the string or the array of a list.
     *
     * @param element an element of the document
     * @return the JSON Pointer; the pointer of the nearest ancestor with a value if the element has none, the empty
     * pointer (the whole JSON) if no ancestor has one
     */
    public String pointerOf(Element element) {
        for (Element current = element; current != null; current = current.getParentElement()) {
            String pointer = elements.get(current);
            if (pointer != null) {
                return pointer;
            }
        }
        return "";
    }

    /**
     * Returns the pointer of the text of an element: the text key ({@code .../$}) if the text is in an object, else
     * the value of the element.
     *
     * @param element an element of the document
     * @return the JSON Pointer, see {@link #pointerOf(Element)}
     */
    public String textPointerOf(Element element) {
        String pointer = texts.get(element);
        return pointer != null ? pointer : pointerOf(element);
    }

    /**
     * Returns the pointer of the value of an attribute.
     *
     * @param attribute an attribute of the document
     * @return the JSON Pointer; the pointer of its element if it has no value of its own
     */
    public String pointerOf(Attribute attribute) {
        String pointer = attributes.get(attribute);
        return pointer != null ? pointer : pointerOf(attribute.getParent());
    }

    /**
     * Returns the pointer of the value a validation error belongs to: the attribute, the text or the element.
     *
     * @param error an error of the document
     * @return the JSON Pointer
     */
    public String pointerOf(XsdValidationError error) {
        return switch (error.target()) {
            case ATTRIBUTE -> pointerOf(error.attribute());
            case TEXT -> textPointerOf(error.element());
            case ELEMENT -> pointerOf(error.element());
        };
    }

}
