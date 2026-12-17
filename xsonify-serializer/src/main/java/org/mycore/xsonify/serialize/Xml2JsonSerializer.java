package org.mycore.xsonify.serialize;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jdom2.Attribute;
import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.Verifier;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.internal.model.JsonAttribute;
import org.mycore.xsonify.serialize.internal.model.JsonChild;
import org.mycore.xsonify.serialize.internal.model.JsonKey;
import org.mycore.xsonify.serialize.internal.model.JsonPrimitive;
import org.mycore.xsonify.serialize.internal.model.JsonRoot;
import org.mycore.xsonify.serialize.internal.model.JsonType;
import org.mycore.xsonify.xml.XmlBuiltInAttributes;
import org.mycore.xsonify.xml.XmlContents;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A serializer that converts XML documents into JSON format based on the provided
 * {@link SerializerSettings} configuration and a {@link SerializerStyle}.
 *
 * <p>Use this serializer by creating an instance with an {@link Xsd} schema
 * and calling the {@link #serialize(Document)} method.</p>
 *
 * <p>Example usage:
 * <pre>{@code
 * Xml2JsonSerializer serializer = new Xml2JsonSerializer(xsd);
 * ObjectNode json = serializer.serialize(document);
 * }</pre>
 */
public final class Xml2JsonSerializer extends SerializerBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Constructs an {@code Xml2JsonSerializer} with the default {@link SerializerSettings} and {@link SerializerStyle}.
     *
     * @param xsd the XML schema definition to use for the serialization process.
     */
    public Xml2JsonSerializer(Xsd xsd) {
        this(xsd, new SerializerSettings());
    }

    /**
     * Constructs an {@code Xml2JsonSerializer} with the specified settings and default {@link SerializerStyle}.
     *
     * @param xsd      the XML schema definition to use for serialization.
     * @param settings the serializer settings to customize the XML-to-JSON process.
     */
    public Xml2JsonSerializer(Xsd xsd, SerializerSettings settings) {
        this(xsd, settings, new SerializerStyle());
    }

    /**
     * Constructs an {@code Xml2JsonSerializer} with specific settings and style.
     *
     * @param xsd      the XML schema definition to use for serialization.
     * @param settings the serializer settings to customize the XML-to-JSON process.
     * @param style    the style configuration for formatting JSON output.
     */
    public Xml2JsonSerializer(Xsd xsd, SerializerSettings settings, SerializerStyle style) {
        super(xsd, settings, style);
    }

    /**
     * Constructs an {@code Xml2JsonSerializer} with the schema, settings and style of another serializer. It shares
     * their description with the other serializer, so it writes the JSON the other one reads (or writes).
     *
     * @param serializer the other serializer, e.g. a {@link Json2XmlSerializer}
     */
    public Xml2JsonSerializer(SerializerBase serializer) {
        super(serializer);
    }

    /**
     * Serializes an XML document into JSON format. Only elements and texts are serialized, see {@link XmlContents}.
     *
     * @param document the XML document to be serialized.
     * @return an {@link ObjectNode} representing the serialized JSON output.
     * @throws SerializationException if an error occurs during serialization.
     */
    public ObjectNode serialize(Document document) throws SerializationException {
        Element root = document.getRootElement();
        SerializationContext rootContext = new SerializationContext(root);
        serializeElement(rootContext);
        if (settings().omitRootElement()) {
            return rootContext.json();
        }
        ObjectNode json = MAPPER.createObjectNode();
        json.set(getName(rootContext), rootContext.json());
        return json;
    }

    private void serializeElement(SerializationContext context)
        throws SerializationException {

        // NAMESPACES
        handleNamespaceDeclaration(context);

        // ATTRIBUTES
        handleAttributes(context);

        // MIXED CONTENT
        if (hasMixedContent(context)) {
            handleMixedContent(context);
            return;
        }

        // TEXT
        if (!context.normalizedText().isEmpty()) {
            handleText(context);
        }

        // ORDER
        ArrayNode order = getOrder(context);
        if (order != null) {
            context.json().set(style().orderKey(), order);
        }

        // CHILDREN
        for (List<SerializationContext> childContextList : context.getGroupedChildren()) {
            SerializationContext firstChildContext = childContextList.getFirst();
            String name = getName(firstChildContext);
            JsonNode childNode = useArray(childContextList) ? serializeChildElements(childContextList)
                : serializeChildElement(firstChildContext, name);
            if (childNode != null) {
                context.json().set(name, childNode);
            }
        }
    }

    private ArrayNode serializeChildElements(List<SerializationContext> contextList)
        throws SerializationException {
        ArrayNode array = MAPPER.createArrayNode();
        for (SerializationContext childContext : contextList) {
            serializeChildElement(childContext, array);
        }
        return array;
    }

    private JsonNode serializeChildElement(SerializationContext context, String propertyName)
        throws SerializationException {
        if (isNilWithoutAttributes(context)) {
            context.parentContext().json().putNull(propertyName);
            return null;
        }
        if (!isNil(context) && hasPlainText(context)) {
            context.parentContext().json().set(propertyName, toJsonValue(context));
            return null;
        }
        serializeElement(context);
        return context.json();
    }

    private void serializeChildElement(SerializationContext context, ArrayNode jsonArray)
        throws SerializationException {
        if (isNilWithoutAttributes(context)) {
            jsonArray.addNull();
            return;
        }
        if (!isNil(context) && hasPlainText(context)) {
            jsonArray.add(toJsonValue(context));
            return;
        }
        serializeElement(context);
        jsonArray.add(context.json());
    }

    /**
     * An element with {@code xsi:nil="true"} has no value. If it has no other attribute, it is null in json, unless
     * namespace declarations have to be kept like for a plain value (see {@link #hasPlainText}).
     * <p>
     * The model describes which elements can be null ({@link JsonChild#nillable()}), the document decides if one is.
     * In a valid document only a nillable element has {@code xsi:nil}. An invalid document can have it on another
     * element; it is null nevertheless, so it isn't lost (json2xml rejects it).
     * </p>
     * <p>
     * A nil element with content is invalid too. It isn't null, so the content isn't lost: it is an object with
     * {@code xsi:nil} and the content, also if its type is a plain value otherwise.
     * </p>
     */
    private boolean isNilWithoutAttributes(SerializationContext context) {
        Element element = context.xmlElement();
        return element.getAttributes().size() == 1
            && isNil(context)
            && element.getChildren().isEmpty()
            && element.getTextTrim().isEmpty()
            && (isSimpleType(context) || !keepsNamespaceDeclarations(context, true));
    }

    /**
     * @return whether the element has {@code xsi:nil="true"}
     */
    private static boolean isNil(SerializationContext context) {
        Attribute nil = context.xmlElement().getAttribute("nil",
            Namespace.getNamespace(XmlNamespaces.XML_SCHEMA_INSTANCE_URI));
        return nil != null && Set.of("true", "1").contains(nil.getValue().trim());
    }

    /**
     * Converts the text of the given element to a JSON value, typed according to the schema, see
     * {@link JsonPrimitive#toJson(String)}. The text is normalized by its type, see
     * {@link SerializationContext#normalizedText()}.
     */
    private JsonNode toJsonValue(SerializationContext context) throws SerializationException {
        JsonPrimitive primitive = detectJsonPrimitive(context);
        if (isList(context)) {
            return primitive.toJsonList(context.normalizedText());
        }
        return primitive.toJson(context.normalizedText());
    }

    private static boolean isList(SerializationContext context) {
        return !context.isXsAnyContent() && context.type() != null
            && JsonPrimitive.isList(context.type().getTextType());
    }

    private JsonPrimitive detectJsonPrimitive(SerializationContext context)
        throws SerializationException {
        if (context.isXsAnyContent()) {
            return JsonPrimitive.STRING;
        }
        if (context.type() == null) {
            throw new SerializationException(
                "Unable to detected primitive for path '" + XmlPath.of(context.xmlElement()) + "'",
                context.resolveException());
        }
        return context.type().getValuePrimitive();
    }

    private String getName(SerializationContext context) {
        return context.name();
    }

    /**
     * Returns the key of an attribute, without the attribute prefix of the style. The key of a declared attribute is
     * built by the model ({@link JsonKey#toKey}). Attributes the schema doesn't declare (allowed by
     * {@code xs:anyAttribute}, content of {@code xs:any}, or built-in like {@code xsi:nil}) keep their qualified name.
     */
    private String getAttributeName(Attribute attribute, ResolvedAttribute resolved) throws SerializationException {
        if (resolved.attribute() != null) {
            return getAttributeName(resolved.attribute().key().toKey(attribute.getNamespace(), attribute.getParent()));
        }
        if (resolved.xsAny() || XmlBuiltInAttributes.is(XmlExpandedName.of(attribute))
            || SerializerSettings.PrefixHandling.RETAIN_ORIGINAL.equals(settings().attributePrefixHandling())) {
            return getAttributeName(attribute.getQualifiedName());
        }
        throw new SerializationException("Unable to serialize path: " + XmlPath.of(attribute),
            resolved.resolveException());
    }

    private String getAttributeName(String attributeName) {
        return style().attributePrefix() + attributeName;
    }

    private String getXmlnsPrefix(SerializationContext context, Namespace namespace) {
        if (namespace.getPrefix().isEmpty()
            || (XmlNamespaces.same(namespace, context.getNamespace()) && context.omitsPrefix())) {
            return style().xmlnsPrefix();
        }
        return style().xmlnsPrefix() + ":" + namespace.getPrefix();
    }

    private boolean hasMixedContent(SerializationContext context) throws SerializationException {
        if (context.isXsAnyContent()) {
            return false;
        }
        if (context.type() == null) {
            throw new SerializationException(
                "Unable to detect mixed content for '" + XmlPath.of(context.xmlElement()) + "'.",
                context.resolveException());
        }
        return context.type().isMixed();
    }

    private boolean useArray(List<SerializationContext> childContextList) throws SerializationException {
        // multiple siblings with the same name can only be represented as array. This also covers elements the
        // schema can't describe (e.g. content of xs:any), otherwise all but the first sibling would be lost.
        if (childContextList.size() > 1) {
            return true;
        }
        JsonChild child = childContextList.getFirst().child();
        if (child != null) {
            return child.cardinality() == JsonChild.Cardinality.ARRAY;
        }
        // content of xs:any and elements the schema doesn't know are not repeatable
        return JsonStructure.ENFORCE_ARRAY.equals(settings().jsonStructure());
    }

    /**
     * Whether the element is written as a plain value, see {@link JsonType.TextForm}: the model decides by the type,
     * the document by the content of the element.
     */
    private boolean hasPlainText(SerializationContext context) {
        JsonType.TextForm textForm = context.type() != null ? context.type().getTextForm()
            : model().getUndeclaredTextForm();
        return switch (textForm) {
            case VALUE -> true;
            case OBJECT -> false;
            case VALUE_OR_OBJECT -> {
                Element element = context.xmlElement();
                yield element.getChildren().isEmpty() && !element.hasAttributes()
                    && !keepsNamespaceDeclarations(context, false);
            }
        };
    }

    /**
     * @param ignoreXsi ignore a declaration of the XML Schema instance namespace, json2xml declares it where it
     *                  writes xsi:nil
     * @return true if the json of the element has to declare namespaces, so it can't be a plain value
     */
    private boolean keepsNamespaceDeclarations(SerializationContext context, boolean ignoreXsi) {
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        if (NamespaceDeclaration.OMIT.equals(namespaceDeclaration)) {
            return false;
        }
        // the topmost xs:any element declares an inherited namespace (see handleNamespaceDeclaration)
        if (declaresInheritedXsAnyNamespace(context)) {
            return true;
        }
        if (context.xmlElement().getNamespacesIntroduced().stream()
            .allMatch(ns -> ignoreXsi && XmlNamespaces.XML_SCHEMA_INSTANCE_URI.equals(ns.getURI()))) {
            return false;
        }
        // we introduce at least one namespace -> check the strategy
        return NamespaceDeclaration.ADD.equals(namespaceDeclaration) || context.isXsAnyContent();
    }

    private boolean isSimpleType(SerializationContext context) {
        if (context.type() == null) {
            // no schema definition available (e.g. content of xs:any) -> the type is unknown
            return false;
        }
        return context.type().getContent() == JsonType.Content.SIMPLE;
    }

    /**
     * Children are grouped by name in json. If siblings with the same name are not adjacent, the grouping changes
     * their order. In this case the parent gets the names of its children in document order, so the original order
     * can be restored. This applies to every content model: the order can be significant in an unbounded xs:choice
     * (e.g. the subdivisions of mods:subject) as well as in xs:sequence or xs:any content. The children themselves
     * are serialized the same way as without order.
     * <p>
     * The model describes which types can have the order key ({@link JsonType#hasOrder()}), the document decides if
     * it is written. For a valid document the order can only change if the type can have the key: a name has to occur
     * twice, apart. An invalid document can repeat a child the type doesn't allow to repeat; its order is written
     * nevertheless, so it isn't lost.
     * </p>
     * <p>
     * Without the key, json2xml brings the children into an order the content model allows if their order is invalid
     * (see {@link org.mycore.xsonify.xsd.XsdChildOrder#toValidOrder}). The order of an invalid document which needs no
     * key, e.g. {@code <c/><a/>} in a sequence of {@code a} and {@code c}, therefore isn't kept by a round trip.
     * </p>
     *
     * @return the names of the children in document order, or null if the grouping retains the order
     */
    private ArrayNode getOrder(SerializationContext context) throws SerializationException {
        List<SerializationContext> children = context.getChildren();
        int position = 0;
        boolean orderChanged = false;
        for (List<SerializationContext> childContextList : context.getGroupedChildren()) {
            for (SerializationContext childContext : childContextList) {
                if (children.get(position++) != childContext) {
                    orderChanged = true;
                }
            }
        }
        if (!orderChanged) {
            return null;
        }
        ArrayNode order = MAPPER.createArrayNode();
        for (SerializationContext childContext : children) {
            order.add(getName(childContext));
        }
        return order;
    }

    private void handleNamespaceDeclaration(SerializationContext context) {
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        if (NamespaceDeclaration.OMIT.equals(namespaceDeclaration) ||
            (NamespaceDeclaration.ADD_IF_XS_ANY.equals(namespaceDeclaration) && !context.isXsAnyContent())) {
            return;
        }
        // introduced namespaces
        Map<String, Namespace> namespaces = new LinkedHashMap<>();
        context.xmlElement().getNamespacesIntroduced()
            .forEach(namespace -> namespaces.putIfAbsent(namespace.getPrefix(), namespace));
        // The namespace of xs:any content can't be derived from the schema. Declare an inherited namespace on the
        // topmost xs:any element, otherwise it would be lost.
        if (declaresInheritedXsAnyNamespace(context)) {
            Namespace elementNamespace = context.getNamespace();
            namespaces.putIfAbsent(elementNamespace.getPrefix(), elementNamespace);
        }
        namespaces.values().forEach(ns -> context.json().put(getXmlnsPrefix(context, ns), ns.getURI()));
    }

    /**
     * Json2xml assumes that the topmost element of xs:any content without namespace declaration has no namespace.
     * If the element inherits a namespace instead, the declaration has to be added to the json.
     */
    private boolean declaresInheritedXsAnyNamespace(SerializationContext context) {
        return context.isXsAnyContentRoot() && !context.getNamespace().getURI().isEmpty();
    }

    private void handleText(SerializationContext context) throws SerializationException {
        context.json().set(style().textKey(), toJsonValue(context));
    }

    private void handleAttributes(SerializationContext context) throws SerializationException {
        for (Attribute attribute : context.xmlElement().getAttributes()) {
            handleAttribute(context, attribute);
        }
    }

    private void handleAttribute(SerializationContext context, Attribute attribute) throws SerializationException {
        ResolvedAttribute resolved = resolveAttribute(context, attribute);
        final String attributeName = getAttributeName(attribute, resolved);
        final String attributeValue = normalize(attribute, resolved);
        if (resolved.attribute() != null && resolved.attribute().omitted()) {
            return;
        }
        JsonPrimitive jsonPrimitive = detectJsonPrimitive(attribute, resolved);
        if (resolved.declaration() != null && JsonPrimitive.isList(resolved.declaration().getType())) {
            context.json().set(attributeName, jsonPrimitive.toJsonList(attributeValue));
            return;
        }
        context.json().set(attributeName, jsonPrimitive.toJson(attributeValue));
    }

    /**
     * Normalizes the whitespace of an attribute value by the type of the attribute, as XML Schema does before it
     * checks the value (see {@link XsdSimpleTypeDefinition#normalize(String)}). The types of the attributes the XML
     * specifications define themselves, like {@code xml:lang}, all collapse whitespace. The value of an attribute
     * without declaration (e.g. allowed by {@code xs:anyAttribute}) is kept as it is.
     */
    private static String normalize(Attribute attribute, ResolvedAttribute resolved) {
        XsdSimpleTypeDefinition type = resolved.declaration() != null ? resolved.declaration().getType() : null;
        if (type != null) {
            return type.normalize(attribute.getValue());
        }
        if (JsonPrimitive.ofBuiltInAttribute(XmlExpandedName.of(attribute)) != null) {
            return XsdSimpleTypeDefinition.WhiteSpace.COLLAPSE.apply(attribute.getValue());
        }
        return attribute.getValue();
    }

    private JsonPrimitive detectJsonPrimitive(Attribute attribute,
        ResolvedAttribute resolved) throws SerializationException {
        JsonPrimitive builtIn
            = JsonPrimitive.ofBuiltInAttribute(XmlExpandedName.of(attribute));
        if (builtIn != null) {
            return builtIn;
        }
        if (resolved.xsAny()) {
            return JsonPrimitive.STRING;
        }
        if (resolved.attribute() == null) {
            throw new SerializationException("Unable to detected primitive for path '" + XmlPath.of(attribute) + "'",
                resolved.resolveException());
        }
        return resolved.attribute().primitive();
    }

    /**
     * Resolves an attribute against the declaration of its element.
     */
    private ResolvedAttribute resolveAttribute(SerializationContext context, Attribute attribute) {
        if (context.isXsAnyContent()) {
            return new ResolvedAttribute(null, true, null);
        }
        JsonType type = context.type();
        if (type == null) {
            return new ResolvedAttribute(null, false, context.resolveException());
        }
        XmlExpandedName name = XmlExpandedName.of(attribute);
        JsonAttribute declared = type.getAttribute(name);
        if (declared != null) {
            return new ResolvedAttribute(declared, false, null);
        }
        if (type.hasAnyAttribute()) {
            return new ResolvedAttribute(null, true, null);
        }
        return new ResolvedAttribute(null, false, new SerializationException(
            "attribute '" + name + "' could not be found in node '" + context.xsdElement().getName() + "'"));
    }

    /**
     * An attribute resolved against the schema.
     *
     * @param attribute         the attribute of the model, or null if it couldn't be resolved
     * @param xsAny             true if the attribute is allowed by xs:any or xs:anyAttribute, without declaration
     * @param resolveException  why the attribute couldn't be resolved otherwise
     */
    private record ResolvedAttribute(JsonAttribute attribute, boolean xsAny,
        SerializationException resolveException) {

        /**
         * @return the declaration of the attribute, or null if it couldn't be resolved
         */
        XsdAttributeDeclaration declaration() {
            return attribute != null ? attribute.declaration() : null;
        }
    }

    private void handleMixedContent(SerializationContext context)
        throws SerializationException {
        if (SerializerSettings.MixedContentHandling.UTF_8_ENCODING.equals(settings().mixedContentHandling())) {
            String mixedContentAsString = XmlContents.encodeStandaloneContent(context.xmlElement());
            if (!mixedContentAsString.isEmpty()) {
                context.json().put(style().mixedContentKey(), mixedContentAsString);
            }
            return;
        }
        serializeMixedContent(context);
    }

    private void serializeMixedContent(SerializationContext context)
        throws SerializationException {
        ArrayNode content = MAPPER.createArrayNode();
        for (Content childContent : context.mixedContent()) {
            if (childContent instanceof Element childElement) {
                serializeMixedContentElement(context, childElement, content);
            } else if (childContent instanceof Text text) {
                // the text of mixed content is kept, the text of a typed element inside it normalized by its type
                String value = context.normalize(text.getText());
                if (!value.isEmpty()) {
                    content.add(value);
                }
            }
        }
        context.json().set(style().mixedContentKey(), content);
    }

    private void serializeMixedContentElement(SerializationContext parentContext, Element element, ArrayNode content)
        throws SerializationException {
        SerializationContext context = new SerializationContext(element, parentContext);
        serializeMixedContentElement(context);
        content.add(context.json());
    }

    private void serializeMixedContentElement(SerializationContext context)
        throws SerializationException {
        // NAME
        String name = getName(context);
        context.json().put(style().mixedContentElementNameKey(), name);

        // NAMESPACES
        handleNamespaceDeclaration(context);

        // ATTRIBUTES
        handleAttributes(context);

        // CHILDREN
        serializeMixedContent(context);
    }

    private class SerializationContext {

        private final Element xmlElement;
        private final SerializationContext parent;
        private XsdElementDeclaration xsdElement;
        private JsonType type;
        private JsonKey key;
        private JsonChild child;
        private final ObjectNode json;
        private List<SerializationContext> children;
        private Collection<List<SerializationContext>> groupedChildren;
        private boolean xsAnyContent;
        private SerializationException resolveException;
        private final String name;
        private List<Content> content;

        public SerializationContext(Element element) throws SerializationException {
            this(element, null);
        }

        public SerializationContext(Element element, SerializationContext parentContext)
            throws SerializationException {
            this.xmlElement = element;
            this.parent = parentContext;
            this.children = null;
            this.groupedChildren = null;
            resolveXsdElement();
            this.json = MAPPER.createObjectNode();
            this.name = buildName();
        }

        /**
         * Resolves the declaration of this element relative to the declaration of the parent element, so each
         * element is resolved only once.
         */
        private void resolveXsdElement() {
            if (parent != null && parent.xsAnyContent) {
                // the path to this element runs through xs:any
                this.xsAnyContent = true;
                return;
            }
            if (parent != null && parent.type == null) {
                // the parent couldn't be resolved, the path to this element fails at the same step
                this.resolveException = parent.resolveException;
                return;
            }
            XmlExpandedName name = XmlExpandedName.of(xmlElement);
            if (parent == null) {
                JsonRoot root = model().getRoot(name);
                if (root == null) {
                    this.resolveException = new SerializationException(name + " could not be found!");
                    return;
                }
                resolved(root.declaration(), root.key());
                return;
            }
            JsonChild jsonChild = parent.type.getChild(name);
            if (jsonChild == null) {
                if (parent.type.hasAny()) {
                    // this element is content of xs:any
                    this.xsAnyContent = true;
                } else {
                    // not defined by the schema (invalid document)
                    this.resolveException = new SerializationException(
                        "element '" + name + "' could not be found in parent '" + parent.xsdElement.getName() + "'");
                }
                return;
            }
            // the same element declared more than once in the content model with different types
            if (jsonChild.declaration() == null) {
                this.resolveException = new SerializationException(
                    "Ambiguous element definition found for '" + name + "': " + jsonChild.declarations());
                return;
            }
            this.child = jsonChild;
            resolved(jsonChild.declaration(), jsonChild.key());
        }

        private void resolved(XsdElementDeclaration declaration, JsonKey jsonKey) {
            this.xsdElement = declaration;
            this.type = model().getType(declaration);
            this.key = jsonKey;
        }

        public Element xmlElement() {
            return xmlElement;
        }

        /**
         * Returns the elements and texts of the element, see {@link XmlContents}. Whether a text which consists only
         * of whitespace is content depends on the type of the element, as in XML Schema: it is content of a simple
         * type, simple content or mixed content; whitespace between the children of element-only content and in an
         * empty element is formatting and ignored. An element without type (content of {@code xs:any}) has the
         * content of {@link XmlContents#getContent(Element)}. A nil element has no content: whitespace an invalid one
         * has is ignored too.
         *
         * @return the elements and texts of the element
         */
        public List<Content> content() {
            if (content == null) {
                content = buildContent();
            }
            return content;
        }

        /**
         * Returns the elements and texts of an element written as mixed content. Unlike {@link #content()}, an element
         * without type keeps the texts which consist only of whitespace: each text is written at its place between the
         * elements, where it can separate words, e.g. {@code <b>Open</b> <i>Source</i>}.
         *
         * @return the elements and texts of the element
         */
        public List<Content> mixedContent() {
            return type == null && !isNil(this) ? XmlContents.getAllContent(xmlElement) : content();
        }

        private List<Content> buildContent() {
            if (type == null && !isNil(this)) {
                return XmlContents.getContent(xmlElement);
            }
            List<Content> allContent = XmlContents.getAllContent(xmlElement);
            if (isNil(this) || type.getContent() == JsonType.Content.ELEMENT_ONLY
                || type.getContent() == JsonType.Content.EMPTY) {
                allContent.removeIf(child -> child instanceof Text text && Verifier.isAllXMLWhitespace(text.getText()));
            }
            return allContent;
        }

        /**
         * @return the concatenated texts of {@link #content()}, unchanged
         */
        public String text() {
            StringBuilder text = new StringBuilder();
            content().stream().filter(Text.class::isInstance).forEach(child -> text.append(child.getValue()));
            return text.toString();
        }

        /**
         * @return the text of {@link #text()}, normalized by {@link #normalize(String)}
         */
        public String normalizedText() {
            return normalize(text());
        }

        /**
         * Normalizes the whitespace of a text by the type of the text, as XML Schema does before it checks the value
         * (see {@link XsdSimpleTypeDefinition#normalize(String)}). The texts of mixed content, of an element without
         * text type (empty or element-only content, which only an invalid document has text in) and of an element
         * without type (content of {@code xs:any}) are kept as they are.
         *
         * @param text a text of this element
         * @return the normalized text
         */
        public String normalize(String text) {
            XsdSimpleTypeDefinition textType = type != null ? type.getTextType() : null;
            return textType != null ? textType.normalize(text) : text;
        }

        public SerializationContext parentContext() {
            return parent;
        }

        public XsdElementDeclaration xsdElement() {
            return xsdElement;
        }

        /**
         * @return the type of this element, null if it is xs:any content or couldn't be resolved
         */
        public JsonType type() {
            return type;
        }

        /**
         * @return the child element of the parent's type this element is, null for the root element, xs:any content
         * and elements which couldn't be resolved
         */
        public JsonChild child() {
            return child;
        }

        /**
         * @return why the declaration of this element couldn't be resolved, null if it could or if this element is
         * xs:any content
         */
        public SerializationException resolveException() {
            return resolveException;
        }

        public ObjectNode json() {
            return json;
        }

        public Namespace getNamespace() {
            return xmlElement.getNamespace();
        }

        /**
         * Content of xs:any has no xsd definition. Elements which are not defined by the schema for other reasons
         * (invalid document) are not xs:any content.
         *
         * @return true if this element is part of xs:any content, at any depth
         */
        public boolean isXsAnyContent() {
            return xsAnyContent;
        }

        /**
         * @return true if this element is the topmost element of xs:any content
         */
        public boolean isXsAnyContentRoot() {
            return isXsAnyContent() && !parent.isXsAnyContent();
        }

        public List<SerializationContext> getChildren() throws SerializationException {
            if (this.children == null) {
                buildChildren();
            }
            return this.children;
        }

        public Collection<List<SerializationContext>> getGroupedChildren() throws SerializationException {
            if (this.groupedChildren == null) {
                buildGroupedChildren();
            }
            return this.groupedChildren;
        }

        private void buildChildren() throws SerializationException {
            this.children = new ArrayList<>();
            for (Element childElement : xmlElement.getChildren()) {
                SerializationContext childContext = new SerializationContext(childElement, this);
                this.children.add(childContext);
            }
        }

        private void buildGroupedChildren() throws SerializationException {
            LinkedHashMap<String, List<SerializationContext>> map = new LinkedHashMap<>();
            for (SerializationContext context : getChildren()) {
                List<SerializationContext> contextList = map.computeIfAbsent(
                    getName(context), xmlName -> new ArrayList<>());
                contextList.add(context);
            }
            this.groupedChildren = map.values();
        }

        /**
         * Builds the key of this element. The key of a declared element is built by the model ({@link
         * JsonKey#toKey}); content of {@code xs:any} keeps its qualified name.
         */
        private String buildName() throws SerializationException {
            if (key != null) {
                return key.toKey(xmlElement.getNamespace(), xmlElement);
            }
            if (xsAnyContent
                || SerializerSettings.PrefixHandling.RETAIN_ORIGINAL.equals(settings().elementPrefixHandling())) {
                return xmlElement.getQualifiedName();
            }
            throw new SerializationException("Unable to serialize path: " + XmlPath.of(xmlElement), resolveException);
        }

        /**
         * @return the key of this element, without prefix
         */
        public String name() {
            return name;
        }

        /**
         * @return true if the key of this element is its local name, although the element is qualified
         */
        public boolean omitsPrefix() {
            return key != null && key.prefixRule() == JsonKey.PrefixRule.NONE;
        }

        @Override
        public String toString() {
            return new XMLOutputter(Format.getPrettyFormat()).outputString(xmlElement);
        }
    }

}
