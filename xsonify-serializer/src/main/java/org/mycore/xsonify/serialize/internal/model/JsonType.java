package org.mycore.xsonify.serialize.internal.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;

/**
 * The JSON form of the elements of one type definition: the properties of their JSON object, and whether they are
 * written as a plain value instead. A named type has one instance for all elements of this type, an anonymous type
 * one for the declaration which contains it. The child elements are referenced by their declarations, see
 * {@link JsonModel#getType(XsdElementDeclaration)}.
 */
public final class JsonType {

    /**
     * The content of the elements of a type.
     */
    public enum Content {
        /**
         * No text and no child elements, attributes only.
         */
        EMPTY,
        /**
         * A simple type: text only, no attributes.
         */
        SIMPLE,
        /**
         * A complex type with simple content: text and attributes.
         */
        SIMPLE_CONTENT,
        /**
         * Child elements and attributes, no text.
         */
        ELEMENT_ONLY,
        /**
         * Text and child elements interleaved, and attributes.
         */
        MIXED
    }

    /**
     * Whether an element of this type is written as a plain value (a string, number or boolean) or as a JSON object.
     * The root element is always an object.
     */
    public enum TextForm {
        /**
         * Always a plain value.
         */
        VALUE,
        /**
         * Always an object; the text, if any, is written under the text key of the style.
         */
        OBJECT,
        /**
         * A plain value if the element has neither attributes nor child elements, and declares no namespace the JSON
         * keeps; otherwise an object.
         */
        VALUE_OR_OBJECT
    }

    private final XmlExpandedName name;

    private final XsdElementDeclaration declaration;

    private final Content content;

    private final XsdSimpleTypeDefinition textType;

    private final JsonPrimitive textPrimitive;

    private final TextForm textForm;

    private final List<JsonAttribute> attributes;

    private final Map<XmlExpandedName, JsonAttribute> attributeIndex;

    private final Map<String, List<JsonAttribute>> attributesByLocalName;

    private final boolean anyAttribute;

    private final List<JsonChild> children;

    private final Map<XmlExpandedName, JsonChild> childIndex;

    private final Map<String, List<JsonChild>> childrenByLocalName;

    private final boolean any;

    private final boolean order;

    JsonType(XsdElementDeclaration declaration, Content content, JsonPrimitive textPrimitive, TextForm textForm,
        List<JsonAttribute> attributes, List<JsonChild> children, boolean order) {
        this.name = declaration.getTypeName();
        this.declaration = Objects.requireNonNull(declaration);
        this.content = Objects.requireNonNull(content);
        this.textType = declaration.getSimpleContentType();
        this.textPrimitive = textPrimitive;
        this.textForm = Objects.requireNonNull(textForm);
        this.attributes = List.copyOf(attributes);
        Map<XmlExpandedName, JsonAttribute> attributeMap = new LinkedHashMap<>();
        this.attributes.forEach(attribute -> attributeMap.putIfAbsent(attribute.name(), attribute));
        this.attributeIndex = Map.copyOf(attributeMap);
        this.attributesByLocalName = byLocalName(this.attributes, attribute -> attribute.name().local());
        this.anyAttribute = declaration.hasAnyAttribute();
        this.children = List.copyOf(children);
        Map<XmlExpandedName, JsonChild> childMap = new LinkedHashMap<>();
        this.children.forEach(child -> childMap.put(child.name(), child));
        this.childIndex = Map.copyOf(childMap);
        this.childrenByLocalName = byLocalName(this.children, child -> child.name().local());
        this.any = declaration.hasAny();
        this.order = order;
    }

    private static <T> Map<String, List<T>> byLocalName(List<T> items, Function<T, String> localName) {
        Map<String, List<T>> byLocalName = new LinkedHashMap<>();
        items.forEach(item -> byLocalName.computeIfAbsent(localName.apply(item), name -> new ArrayList<>()).add(item));
        byLocalName.replaceAll((name, list) -> List.copyOf(list));
        return Map.copyOf(byLocalName);
    }

    /**
     * @return the name of the type, or null if it is anonymous
     */
    public XmlExpandedName getName() {
        return name;
    }

    /**
     * Returns a local name for the type. A named type is shared by all its declarations, so the type doesn't expose
     * a declaration: per-declaration properties like {@code nillable} are read from the declarations themselves.
     *
     * @return the local name of the type, or for an anonymous type the local name of the element declaration which
     * contains it
     */
    public String getLocalName() {
        return name != null ? name.local() : declaration.getLocalName();
    }

    /**
     * @return the content of the elements
     */
    public Content getContent() {
        return content;
    }

    /**
     * @return true if the content is mixed, see {@link Content#MIXED}
     */
    public boolean isMixed() {
        return content == Content.MIXED;
    }

    /**
     * @return the simple type of the text, null if the elements have no text (empty, element-only or mixed content)
     */
    public XsdSimpleTypeDefinition getTextType() {
        return textType;
    }

    /**
     * @return the JSON type of the text, null if the elements have no text
     */
    public JsonPrimitive getTextPrimitive() {
        return textPrimitive;
    }

    /**
     * @return the JSON type of the plain value, see {@link TextForm}: the type of the text, or string if the elements
     * have no typed text (an empty element is an empty string, a mixed one its text)
     */
    public JsonPrimitive getValuePrimitive() {
        return textPrimitive != null ? textPrimitive : JsonPrimitive.STRING;
    }

    /**
     * @return whether the elements are written as plain value or as object
     */
    public TextForm getTextForm() {
        return textForm;
    }

    /**
     * @return the attributes, including omitted ones (see {@link JsonAttribute#omitted()})
     */
    public List<JsonAttribute> getAttributes() {
        return attributes;
    }

    /**
     * @param name the expanded name of the attribute
     * @return the attribute, or null if the type has no such attribute
     */
    public JsonAttribute getAttribute(XmlExpandedName name) {
        return attributeIndex.get(name);
    }

    /**
     * Returns the attributes with a local name: json2xml finds the attribute of a key by its local name, whether the
     * key has a prefix or not.
     *
     * @param localName the local name
     * @return the attributes, in the order of {@link #getAttributes()}, empty if there are none
     */
    public List<JsonAttribute> getAttributesByLocalName(String localName) {
        return attributesByLocalName.getOrDefault(localName, List.of());
    }

    /**
     * @return true if the type allows any attribute ({@code xs:anyAttribute})
     */
    public boolean hasAnyAttribute() {
        return anyAttribute;
    }

    /**
     * @return the child elements in the order of the content model; for mixed content they are written as part of
     * the mixed content
     */
    public List<JsonChild> getChildren() {
        return children;
    }

    /**
     * @param name the expanded name of the child element
     * @return the child, or null if the type has no such child element
     */
    public JsonChild getChild(XmlExpandedName name) {
        return childIndex.get(name);
    }

    /**
     * Returns the child elements with a local name: json2xml finds the element of a key by its local name, whether
     * the key has a prefix or not.
     *
     * @param localName the local name
     * @return the child elements, in the order of {@link #getChildren()}, empty if there are none
     */
    public List<JsonChild> getChildrenByLocalName(String localName) {
        return childrenByLocalName.getOrDefault(localName, List.of());
    }

    /**
     * @return true if the content model contains an {@code xs:any} wildcard: elements the schema doesn't describe
     */
    public boolean hasAny() {
        return any;
    }

    /**
     * Whether the object can have the order key of the style: grouping the children by name can change their order,
     * because a child is repeatable (also by occurring more than once in the content model) or the content model
     * contains {@code xs:any}. xml2json writes the key only if the order of a document actually changes, which for a
     * valid document implies this.
     *
     * @return true if the object can have the order key
     */
    public boolean hasOrder() {
        return order;
    }

    @Override
    public String toString() {
        return name != null ? name.toString() : "anonymous type of " + declaration;
    }

}
