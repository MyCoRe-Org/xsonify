package org.mycore.xsonify.serialize;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.detector.XsdDetectorException;
import org.mycore.xsonify.serialize.detector.XsdJsonPrimitiveDetector;
import org.mycore.xsonify.xml.XmlAttribute;
import org.mycore.xsonify.xml.XmlBuiltInAttributes;
import org.mycore.xsonify.xml.XmlContent;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlElement;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xml.XmlText;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAnyException;
import org.mycore.xsonify.xsd.XsdBuiltInDatatypes;
import org.mycore.xsonify.xsd.XsdException;
import org.mycore.xsonify.xsd.node.XsdAttribute;
import org.mycore.xsonify.xsd.node.XsdDatatype;
import org.mycore.xsonify.xsd.node.XsdElement;
import org.mycore.xsonify.xsd.node.XsdNode;
import org.mycore.xsonify.xsd.node.XsdSimpleType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A serializer that converts XML documents into JSON format based on the provided
 * {@link SerializerSettings} configuration and a {@link SerializerStyle}.
 *
 * <p>Use this serializer by creating an instance with an {@link Xsd} schema
 * and calling the {@link #serialize(XmlDocument)} method.</p>
 *
 * <p>Example usage:
 * <pre>{@code
 * Xml2JsonSerializer serializer = new Xml2JsonSerializer(xsd);
 * ObjectNode json = serializer.serialize(xmlDocument);
 * }</pre>
 */
public class Xml2JsonSerializer extends SerializerBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Constructs an {@code Xml2JsonSerializer} with the default {@link SerializerSettings} and {@link SerializerStyle}.
     *
     * @param xsd the XML schema definition to use for the serialization process.
     * @throws SerializationException if the serializer cannot be initialized with the provided schema.
     */
    public Xml2JsonSerializer(Xsd xsd) throws SerializationException {
        this(xsd, new SerializerSettings());
    }

    /**
     * Constructs an {@code Xml2JsonSerializer} with the specified settings and default {@link SerializerStyle}.
     *
     * @param xsd      the XML schema definition to use for serialization.
     * @param settings the serializer settings to customize the XML-to-JSON process.
     * @throws SerializationException if initialization fails with the provided schema or settings.
     */
    public Xml2JsonSerializer(Xsd xsd, SerializerSettings settings) throws SerializationException {
        this(xsd, settings, new SerializerStyle());
    }

    /**
     * Constructs an {@code Xml2JsonSerializer} with specific settings and style.
     *
     * @param xsd      the XML schema definition to use for serialization.
     * @param settings the serializer settings to customize the XML-to-JSON process.
     * @param style    the style configuration for formatting JSON output.
     * @throws SerializationException if initialization fails with the provided schema, settings, or style.
     */
    public Xml2JsonSerializer(Xsd xsd, SerializerSettings settings, SerializerStyle style)
        throws SerializationException {
        super(xsd, settings, style);
    }

    /**
     * Serializes an XML document into JSON format.
     *
     * @param document the XML document to be serialized.
     * @return an {@link ObjectNode} representing the serialized JSON output.
     * @throws SerializationException if an error occurs during serialization.
     */
    public ObjectNode serialize(XmlDocument document) throws SerializationException {
        try {
            XmlElement root = document.getRoot();
            SerializationContext rootContext = new SerializationContext(root);
            serializeElement(rootContext);
            if (settings().omitRootElement()) {
                return rootContext.json();
            }
            ObjectNode json = MAPPER.createObjectNode();
            json.set(getName(rootContext), rootContext.json());
            return json;
        } catch (XsdDetectorException | XsdAnyException exception) {
            throw new SerializationException(exception);
        }
    }

    private void serializeElement(SerializationContext context)
        throws SerializationException, XsdDetectorException, XsdAnyException {

        XmlElement element = context.xmlElement();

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
        if (element.hasText()) {
            handleText(context);
        }

        // ORDER
        ArrayNode order = getOrder(context);
        if (order != null) {
            context.json().set(style().orderKey(), order);
        }

        // CHILDREN
        for (List<SerializationContext> childContextList : context.getGroupedChildren()) {
            SerializationContext firstChildContext = childContextList.get(0);
            String name = getName(firstChildContext);
            JsonNode childNode = useArray(childContextList) ? serializeChildElements(childContextList)
                : serializeChildElement(firstChildContext, name);
            if (childNode != null) {
                context.json().set(name, childNode);
            }
        }
    }

    private ArrayNode serializeChildElements(List<SerializationContext> contextList)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        ArrayNode array = MAPPER.createArrayNode();
        for (SerializationContext childContext : contextList) {
            serializeChildElement(childContext, array);
        }
        return array;
    }

    private JsonNode serializeChildElement(SerializationContext context, String propertyName)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        XmlElement xmlElement = context.xmlElement();
        if (hasPlainText(context)) {
            context.parentContext().json().set(propertyName, toJsonValue(context));
            return null;
        }
        serializeElement(context);
        return context.json();
    }

    private void serializeChildElement(SerializationContext context, ArrayNode jsonArray)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        XmlElement xmlElement = context.xmlElement();
        if (hasPlainText(context)) {
            jsonArray.add(toJsonValue(context));
            return;
        }
        serializeElement(context);
        jsonArray.add(context.json());
    }

    private String getText(XmlElement childElement) {
        return settings().normalizeText() ? childElement.getTextNormalized() : childElement.getText();
    }

    /**
     * Converts the text of the given element to a JSON value, typed according to the schema.
     */
    private JsonNode toJsonValue(SerializationContext context) throws XsdDetectorException {
        XmlElement element = context.xmlElement();
        return toJsonValue(detectJsonPrimitive(context), element.getTextNormalized(), getText(element));
    }

    private XsdJsonPrimitiveDetector.JsonPrimitive detectJsonPrimitive(SerializationContext context)
        throws XsdDetectorException {
        if (context.isXsAnyContent()) {
            return XsdJsonPrimitiveDetector.JsonPrimitive.STRING;
        }
        if (context.xsdElement() == null) {
            throw new XsdDetectorException(
                "Unable to detected primitive for path '" + XmlPath.of(context.xmlElement()) + "'",
                context.resolveException());
        }
        return jsonPrimitiveDetector().detect(context.xsdElement());
    }

    /**
     * Converts a text value to a JSON value of the given primitive type.
     *
     * <p>xs:boolean accepts {@code true}, {@code false}, {@code 1} and {@code 0}. Values that have no lossless JSON
     * representation of the requested type, for example the xs:double values {@code INF}, {@code -INF} and
     * {@code NaN}, or a value that does not match the type at all, are kept as JSON strings.</p>
     *
     * @param primitive      the detected primitive type, {@code null} is treated as string
     * @param normalizedText the whitespace normalized text, used to parse booleans and numbers
     * @param text           the text used for strings
     * @return the JSON value
     */
    private static JsonNode toJsonValue(XsdJsonPrimitiveDetector.JsonPrimitive primitive, String normalizedText,
        String text) {
        JsonNodeFactory factory = MAPPER.getNodeFactory();
        if (XsdJsonPrimitiveDetector.JsonPrimitive.BOOLEAN.equals(primitive)) {
            switch (normalizedText) {
                case "true", "1" -> {
                    return factory.booleanNode(true);
                }
                case "false", "0" -> {
                    return factory.booleanNode(false);
                }
                default -> {
                    return factory.textNode(text);
                }
            }
        }
        if (XsdJsonPrimitiveDetector.JsonPrimitive.NUMBER.equals(primitive)) {
            try {
                return factory.numberNode(new BigDecimal(normalizedText));
            } catch (NumberFormatException notANumber) {
                return factory.textNode(text);
            }
        }
        return factory.textNode(text);
    }

    private String getName(SerializationContext context) throws XsdDetectorException {
        XmlElement element = context.xmlElement();
        return context.omitElementPrefix ? element.getLocalName() : element.getQualifiedName().toString();
    }

    private String getAttributeName(SerializationContext context, XmlAttribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        if (SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT.equals(settings().attributePrefixHandling())) {
            boolean hasNameConflict = hasPrefixConflict(context, attribute, resolved);
            return getAttributeName(hasNameConflict ? attribute.getQualifiedName() : attribute.getLocalName());
        }
        return getAttributeName(attribute.getQualifiedName());
    }

    private boolean hasPrefixConflict(SerializationContext context, XmlAttribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        if (resolved.xsAny()) {
            return true;
        }
        if (resolved.declaration() == null) {
            if (XmlBuiltInAttributes.is(attribute.getExpandedName())) {
                return true;
            }
            throw new XsdDetectorException("Unable to serialize path: " + XmlPath.of(attribute),
                resolved.resolveException());
        }
        return prefixConflictDetector().hasAttributeConflict(context.xsdElement(), resolved.declaration());
    }

    private String getAttributeName(String attributeName) {
        return style().attributePrefix() + attributeName;
    }

    private String getXmlnsPrefix(SerializationContext context, XmlNamespace namespace) {
        if (namespace.prefix().isEmpty() || (namespace.equals(context.getNamespace()) && context.omitElementPrefix)) {
            return style().xmlnsPrefix();
        }
        return style().xmlnsPrefix() + ":" + namespace.prefix();
    }

    private boolean hasMixedContent(SerializationContext context) throws XsdDetectorException {
        if (context.isXsAnyContent()) {
            return false;
        }
        if (context.xsdElement() == null) {
            throw new XsdDetectorException(
                "Unable to detect mixed content for '" + XmlPath.of(context.xmlElement()) + "'.",
                context.resolveException());
        }
        return mixedContentDetector().isMixed(context.xsdElement());
    }

    private boolean useArray(List<SerializationContext> childContextList) throws XsdDetectorException {
        // multiple siblings with the same name can only be represented as array. This also covers elements the
        // schema can't describe (e.g. content of xs:any), otherwise all but the first sibling would be lost.
        if (childContextList.size() > 1) {
            return true;
        }
        if (this.repeatableElementDetector() != null) {
            return this.repeatableElementDetector().detect(childContextList.get(0).xmlElement());
        }
        return SerializerSettings.JsonStructure.ENFORCE_ARRAY.equals(settings().jsonStructure());
    }

    private boolean hasPlainText(SerializationContext context) throws SerializationException {
        XmlElement element = context.xmlElement();
        // ALWAYS WRAP
        if (SerializerSettings.PlainTextHandling.ALWAYS_WRAP.equals(settings().plainTextHandling())) {
            return false;
        }
        // SIMPLETYPE
        if (isSimpleType(context)) {
            return true;
        }
        // NOT a SIMPLETYPE
        if (SerializerSettings.PlainTextHandling.SIMPLIFY_SIMPLETYPE.equals(settings().plainTextHandling())) {
            return false;
        }
        // check elements and attributes
        if (element.hasElements() || element.hasAttributes()) {
            return false;
        }
        // the topmost xs:any element declares an inherited namespace (see handleNamespaceDeclaration)
        if (declaresInheritedXsAnyNamespace(context)
            && !NamespaceDeclaration.OMIT.equals(settings().namespaceDeclaration())) {
            return false;
        }
        // check namespaces
        if (element.getNamespacesIntroduced().isEmpty()) {
            return true;
        }
        // we introduce at least one namespace -> check the strategy
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        if (NamespaceDeclaration.OMIT.equals(namespaceDeclaration)) {
            return true;
        }
        if (NamespaceDeclaration.ADD.equals(namespaceDeclaration)) {
            return false;
        }
        return !context.isXsAnyContent();
    }

    private boolean isSimpleType(SerializationContext context) throws SerializationException {
        if (context.xsdElement() == null) {
            // no schema definition available (e.g. content of xs:any) -> the type is unknown
            return false;
        }
        XsdElement xsdElement = context.xsdElement().getReferenceOrSelf();
        // check @type
        String type = xsdElement.getElement().getAttribute("type", XmlNamespace.EMPTY.uri());
        if (type != null) {
            if (XsdBuiltInDatatypes.is(XmlExpandedName.of(type))) {
                return true;
            }
            XsdDatatype datatype = xsdElement.getDatatype();
            return XsdSimpleType.TYPE.equals(datatype.getType());
        }
        // check first child
        if (xsdElement.getChildren().isEmpty()) {
            throw new SerializationException("XsdNode has neither @type nor any children '" + xsdElement + "'.");
        }
        XsdNode child = xsdElement.getChildren().get(0);
        // TODO extension/restriction
        return XsdSimpleType.TYPE.equals(child.getType());
    }

    /**
     * Children are grouped by name in json. If siblings with the same name are not adjacent, the grouping changes
     * their order. In this case the parent gets the names of its children in document order, so the original order
     * can be restored. This applies to every content model: the order can be significant in an unbounded xs:choice
     * (e.g. the subdivisions of mods:subject) as well as in xs:sequence or xs:any content. The children themselves
     * are serialized the same way as without order.
     *
     * @return the names of the children in document order, or null if the grouping retains the order
     */
    private ArrayNode getOrder(SerializationContext context) throws XsdDetectorException {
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
        Map<String, XmlNamespace> namespaces = new LinkedHashMap<>(context.xmlElement().getNamespacesIntroduced());
        // The namespace of xs:any content can't be derived from the schema. Declare an inherited namespace on the
        // topmost xs:any element, otherwise it would be lost.
        if (declaresInheritedXsAnyNamespace(context)) {
            XmlNamespace elementNamespace = context.getNamespace();
            namespaces.putIfAbsent(elementNamespace.prefix(), elementNamespace);
        }
        namespaces.values().forEach(ns -> context.json().put(getXmlnsPrefix(context, ns), ns.uri()));
    }

    /**
     * Json2xml assumes that the topmost element of xs:any content without namespace declaration has no namespace.
     * If the element inherits a namespace instead, the declaration has to be added to the json.
     */
    private boolean declaresInheritedXsAnyNamespace(SerializationContext context) {
        return context.isXsAnyContentRoot() && !XmlNamespace.EMPTY.equals(context.getNamespace());
    }

    private void handleText(SerializationContext context) throws XsdDetectorException {
        context.json().set(style().textKey(), toJsonValue(context));
    }

    private void handleAttributes(SerializationContext context) throws XsdDetectorException {
        for (XmlAttribute attribute : context.xmlElement().getAttributes()) {
            XsdAttribute xsdAttribute = null;
            if (context.xsdElement() != null) {
                xsdAttribute = context.xsdElement().getXsdAttribute(attribute.getExpandedName());
            }
            handleAttribute(context, attribute, xsdAttribute);
        }
    }

    private void handleAttribute(SerializationContext context, XmlAttribute attribute, XsdAttribute xsdAttribute)
        throws XsdDetectorException {
        ResolvedAttribute resolved = resolveAttribute(context, attribute);
        final String attributeName = getAttributeName(context, attribute, resolved);
        final String attributeValue = attribute.getValue();
        FixedAttributeHandling fixedAttributeHandling = settings().fixedAttributeHandling();
        if ((FixedAttributeHandling.OMIT_FULLY.equals(fixedAttributeHandling) ||
            FixedAttributeHandling.OMIT_IN_JSON.equals(fixedAttributeHandling))
            && xsdAttribute != null && xsdAttribute.getEffectiveFixedValue() != null) {
            return;
        }
        XsdJsonPrimitiveDetector.JsonPrimitive jsonPrimitive = detectJsonPrimitive(attribute, resolved);
        context.json().set(attributeName, toJsonValue(jsonPrimitive, attributeValue.trim(), attributeValue));
    }

    private XsdJsonPrimitiveDetector.JsonPrimitive detectJsonPrimitive(XmlAttribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        XsdJsonPrimitiveDetector.JsonPrimitive builtIn
            = XsdJsonPrimitiveDetector.detectBuiltInAttribute(attribute.getExpandedName());
        if (builtIn != null) {
            return builtIn;
        }
        if (resolved.xsAny()) {
            return XsdJsonPrimitiveDetector.JsonPrimitive.STRING;
        }
        if (resolved.declaration() == null) {
            throw new XsdDetectorException("Unable to detected primitive for path '" + XmlPath.of(attribute) + "'",
                resolved.resolveException());
        }
        return jsonPrimitiveDetector().detect(resolved.declaration());
    }

    /**
     * Resolves an attribute against the declaration of its element, with the same result as resolving the path of
     * the attribute from the root ({@link Xsd#resolvePath(XmlPath)}).
     */
    private ResolvedAttribute resolveAttribute(SerializationContext context, XmlAttribute attribute) {
        if (context.isXsAnyContent()) {
            return new ResolvedAttribute(null, true, null);
        }
        if (context.xsdElement() == null) {
            return new ResolvedAttribute(null, false, context.resolveException());
        }
        try {
            return new ResolvedAttribute(xsd().resolveAttribute(context.xsdElement(), attribute.getName()), false,
                null);
        } catch (XsdAnyException anyException) {
            return new ResolvedAttribute(null, true, null);
        } catch (XsdException xsdException) {
            return new ResolvedAttribute(null, false, xsdException);
        }
    }

    /**
     * An attribute resolved against the schema.
     *
     * @param declaration       the attribute declaration, or null if it couldn't be resolved
     * @param xsAny             true if the attribute is allowed by xs:any or xs:anyAttribute, without declaration
     * @param resolveException  why the attribute couldn't be resolved otherwise
     */
    private record ResolvedAttribute(XsdAttribute declaration, boolean xsAny, XsdException resolveException) {
    }

    private void handleMixedContent(SerializationContext context)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        if (SerializerSettings.MixedContentHandling.UTF_8_ENCODING.equals(settings().mixedContentHandling())) {
            String mixedContentAsString = context.xmlElement().encodeContent(StandardCharsets.UTF_8);
            if (!mixedContentAsString.isEmpty()) {
                context.json().put(style().mixedContentKey(), mixedContentAsString);
            }
            return;
        }
        serializeMixedContent(context);
    }

    private void serializeMixedContent(SerializationContext context)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        ArrayNode content = MAPPER.createArrayNode();
        if (settings().normalizeText()) {
            for (XmlElement.TrailingInfo trailingInfo : context.xmlElement().trailingContent()) {
                XmlContent childContent = trailingInfo.content();
                if (childContent instanceof XmlElement) {
                    serializeMixedContentElement(context, (XmlElement) childContent, content);
                } else if (childContent instanceof XmlText) {
                    serializeMixedContentText((XmlText) childContent, content, true, trailingInfo.trailing());
                }
            }
        } else {
            for (XmlContent childContent : context.xmlElement().getContent()) {
                if (childContent instanceof XmlElement) {
                    serializeMixedContentElement(context, (XmlElement) childContent, content);
                } else if (childContent instanceof XmlText) {
                    serializeMixedContentText((XmlText) childContent, content, false, false);
                }
            }
        }
        context.json().set(style().mixedContentKey(), content);
    }

    private void serializeMixedContentText(XmlText text, ArrayNode content, boolean normalize, boolean trailing) {
        String textAsString = normalize ? text.normalize() : text.get();
        if (normalize && trailing) {
            textAsString += " ";
        }
        content.add(textAsString);
    }

    private void serializeMixedContentElement(SerializationContext parentContext, XmlElement element, ArrayNode content)
        throws SerializationException, XsdDetectorException, XsdAnyException {
        SerializationContext context = new SerializationContext(element, parentContext);
        serializeMixedContentElement(context);
        content.add(context.json());
    }

    private void serializeMixedContentElement(SerializationContext context)
        throws SerializationException, XsdDetectorException, XsdAnyException {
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

        private final XmlElement xmlElement;
        private final SerializationContext parent;
        private XsdElement xsdElement;
        private final ObjectNode json;
        private List<SerializationContext> children;
        private Collection<List<SerializationContext>> groupedChildren;
        private boolean xsAnyContent;
        private XsdException resolveException;
        private final boolean omitElementPrefix;

        public SerializationContext(XmlElement element) throws XsdDetectorException {
            this(element, null);
        }

        public SerializationContext(XmlElement element, SerializationContext parentContext)
            throws XsdDetectorException {
            this.xmlElement = element;
            this.parent = parentContext;
            this.children = null;
            this.groupedChildren = null;
            resolveXsdElement();
            this.json = MAPPER.createObjectNode();
            this.omitElementPrefix = omitPrefix();
        }

        /**
         * Resolves the declaration of this element relative to the declaration of the parent element. This gives the
         * same result as resolving the path from the root ({@link Xsd#resolveXmlElement(XmlElement)}), but each
         * element is resolved only once.
         */
        private void resolveXsdElement() {
            if (parent != null && parent.xsAnyContent) {
                // the path to this element runs through xs:any
                this.xsAnyContent = true;
                return;
            }
            if (parent != null && parent.xsdElement == null) {
                // the parent couldn't be resolved, the path to this element fails at the same step
                this.resolveException = parent.resolveException;
                return;
            }
            try {
                this.xsdElement = parent == null ? xsd().resolveRootElement(xmlElement.getName())
                    : xsd().resolveChildElement(parent.xsdElement, xmlElement.getName());
            } catch (XsdAnyException anyException) {
                // this element is content of xs:any
                this.xsAnyContent = true;
            } catch (XsdException exception) {
                // not defined by the schema (invalid document) or ambiguous
                this.resolveException = exception;
            }
        }

        public XmlElement xmlElement() {
            return xmlElement;
        }

        public SerializationContext parentContext() {
            return parent;
        }

        public XsdElement xsdElement() {
            return xsdElement;
        }

        /**
         * @return why the declaration of this element couldn't be resolved, null if it could or if this element is
         * xs:any content
         */
        public XsdException resolveException() {
            return resolveException;
        }

        public ObjectNode json() {
            return json;
        }

        public XmlNamespace parentNamespace() {
            return parent != null ? parent.getNamespace() : null;
        }

        public XmlNamespace getNamespace() {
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

        public List<SerializationContext> getChildren() throws XsdDetectorException {
            if (this.children == null) {
                buildChildren();
            }
            return this.children;
        }

        public Collection<List<SerializationContext>> getGroupedChildren() throws XsdDetectorException {
            if (this.groupedChildren == null) {
                buildGroupedChildren();
            }
            return this.groupedChildren;
        }

        private void buildChildren() throws XsdDetectorException {
            this.children = new ArrayList<>();
            for (XmlElement childElement : xmlElement.getElements()) {
                SerializationContext childContext = new SerializationContext(childElement, this);
                this.children.add(childContext);
            }
        }

        private void buildGroupedChildren() throws XsdDetectorException {
            LinkedHashMap<String, List<SerializationContext>> map = new LinkedHashMap<>();
            for (SerializationContext context : getChildren()) {
                List<SerializationContext> contextList = map.computeIfAbsent(
                    getName(context), xmlName -> new ArrayList<>());
                contextList.add(context);
            }
            this.groupedChildren = map.values();
        }

        private boolean omitPrefix() throws XsdDetectorException {
            if (SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT.equals(settings().elementPrefixHandling())) {
                return !hasPrefixConflict();
            }
            return false;
        }

        private boolean hasPrefixConflict() throws XsdDetectorException {
            if (xsAnyContent) {
                return true;
            }
            if (xsdElement == null) {
                throw new XsdDetectorException("Unable to serialize path: " + XmlPath.of(xmlElement),
                    resolveException);
            }
            return parent != null && prefixConflictDetector().hasElementConflict(parent.xsdElement, xsdElement);
        }

        @Override
        public String toString() {
            return xmlElement.toPrettyXml();
        }
    }

}
