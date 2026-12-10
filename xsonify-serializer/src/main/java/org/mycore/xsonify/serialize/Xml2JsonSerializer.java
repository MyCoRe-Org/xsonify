package org.mycore.xsonify.serialize;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jdom2.Attribute;
import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.detector.XsdDetectorException;
import org.mycore.xsonify.serialize.detector.XsdJsonPrimitiveDetector;
import org.mycore.xsonify.serialize.detector.XsdPrefixConflictDetector;
import org.mycore.xsonify.xml.XmlBuiltInAttributes;
import org.mycore.xsonify.xml.XmlContents;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAnyException;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdException;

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
 * and calling the {@link #serialize(Document)} method.</p>
 *
 * <p>Example usage:
 * <pre>{@code
 * Xml2JsonSerializer serializer = new Xml2JsonSerializer(xsd);
 * ObjectNode json = serializer.serialize(document);
 * }</pre>
 */
public class Xml2JsonSerializer extends SerializerBase {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final XsdPrefixConflictDetector prefixConflictDetector;

    /**
     * The prefixes the schema documents bind to a namespace URI, in the order of the documents.
     */
    private final Map<String, Set<String>> schemaPrefixes;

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
        boolean omitPrefixes = SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT.equals(settings.attributePrefixHandling())
            || SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT.equals(settings.elementPrefixHandling());
        this.prefixConflictDetector = omitPrefixes ? new XsdPrefixConflictDetector(xsd) : null;
        this.schemaPrefixes = collectSchemaPrefixes(xsd);
    }

    private static Map<String, Set<String>> collectSchemaPrefixes(Xsd xsd) {
        Map<String, Set<String>> prefixes = new LinkedHashMap<>();
        xsd.collectNamespaces().forEach((prefix, namespaces) -> {
            if (!prefix.isEmpty()) {
                namespaces.forEach(namespace -> prefixes
                    .computeIfAbsent(namespace.getURI(), uri -> new LinkedHashSet<>()).add(prefix));
            }
        });
        prefixes.replaceAll((uri, uriPrefixes) -> Collections.unmodifiableSet(uriPrefixes));
        return Collections.unmodifiableMap(prefixes);
    }

    /**
     * Serializes an XML document into JSON format. Only elements and texts are serialized, see {@link XmlContents}.
     *
     * @param document the XML document to be serialized.
     * @return an {@link ObjectNode} representing the serialized JSON output.
     * @throws SerializationException if an error occurs during serialization.
     */
    public ObjectNode serialize(Document document) throws SerializationException {
        try {
            Element root = document.getRootElement();
            SerializationContext rootContext = new SerializationContext(root);
            serializeElement(rootContext);
            if (settings().omitRootElement()) {
                return rootContext.json();
            }
            ObjectNode json = MAPPER.createObjectNode();
            json.set(getName(rootContext), rootContext.json());
            return json;
        } catch (XsdDetectorException exception) {
            throw new SerializationException(exception);
        }
    }

    private void serializeElement(SerializationContext context)
        throws XsdDetectorException {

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
        if (context.hasText()) {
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
        throws XsdDetectorException {
        ArrayNode array = MAPPER.createArrayNode();
        for (SerializationContext childContext : contextList) {
            serializeChildElement(childContext, array);
        }
        return array;
    }

    private JsonNode serializeChildElement(SerializationContext context, String propertyName)
        throws XsdDetectorException {
        if (hasPlainText(context)) {
            context.parentContext().json().set(propertyName, toJsonValue(context));
            return null;
        }
        serializeElement(context);
        return context.json();
    }

    private void serializeChildElement(SerializationContext context, ArrayNode jsonArray)
        throws XsdDetectorException {
        if (hasPlainText(context)) {
            jsonArray.add(toJsonValue(context));
            return;
        }
        serializeElement(context);
        jsonArray.add(context.json());
    }

    private String getText(SerializationContext context) {
        return settings().normalizeText() ? context.textNormalized() : context.text();
    }

    /**
     * Converts the text of the given element to a JSON value, typed according to the schema.
     */
    private JsonNode toJsonValue(SerializationContext context) throws XsdDetectorException {
        return toJsonValue(detectJsonPrimitive(context), context.textNormalized(), getText(context));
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
        return XsdJsonPrimitiveDetector.detect(context.xsdElement());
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

    private String getName(SerializationContext context) {
        Element element = context.xmlElement();
        return context.omitElementPrefix ? element.getName() : element.getQualifiedName();
    }

    private String getAttributeName(SerializationContext context, Attribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        if (SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT.equals(settings().attributePrefixHandling())) {
            boolean hasNameConflict = hasPrefixConflict(context, attribute, resolved);
            return getAttributeName(hasNameConflict ? getSchemaQualifiedName(attribute, resolved) : attribute.getName());
        }
        return getAttributeName(attribute.getQualifiedName());
    }

    /**
     * Returns the qualified name of a declared attribute with a prefix the schema documents bind to its namespace,
     * e.g. {@code xlink:type} for {@code attns0:type}. json2xml resolves such a prefix from the schema, so the json
     * doesn't need the declaration of the document's prefix. The document's prefix is kept if the schema documents
     * use it as well, if they don't bind the namespace to a prefix, or if the schema's prefix is bound to another
     * namespace in the document.
     */
    private String getSchemaQualifiedName(Attribute attribute, ResolvedAttribute resolved) {
        Namespace namespace = attribute.getNamespace();
        if (resolved.declaration() == null || namespace.getURI().isEmpty()
            || Namespace.XML_NAMESPACE.getURI().equals(namespace.getURI())) {
            return attribute.getQualifiedName();
        }
        Set<String> prefixes = schemaPrefixes.get(namespace.getURI());
        if (prefixes == null || prefixes.contains(namespace.getPrefix())) {
            return attribute.getQualifiedName();
        }
        Element parent = attribute.getParent();
        for (String prefix : prefixes) {
            Namespace inScope = parent.getNamespace(prefix);
            if (inScope == null || inScope.getURI().equals(namespace.getURI())) {
                return prefix + ":" + attribute.getName();
            }
        }
        return attribute.getQualifiedName();
    }

    private boolean hasPrefixConflict(SerializationContext context, Attribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        if (resolved.xsAny()) {
            return true;
        }
        if (resolved.declaration() == null) {
            if (XmlBuiltInAttributes.is(XmlExpandedName.of(attribute))) {
                return true;
            }
            throw new XsdDetectorException("Unable to serialize path: " + XmlPath.of(attribute),
                resolved.resolveException());
        }
        return prefixConflictDetector.hasAttributeConflict(context.xsdElement(), resolved.declaration());
    }

    private String getAttributeName(String attributeName) {
        return style().attributePrefix() + attributeName;
    }

    private String getXmlnsPrefix(SerializationContext context, Namespace namespace) {
        if (namespace.getPrefix().isEmpty()
            || (XmlNamespaces.same(namespace, context.getNamespace()) && context.omitElementPrefix)) {
            return style().xmlnsPrefix();
        }
        return style().xmlnsPrefix() + ":" + namespace.getPrefix();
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
        return context.xsdElement().isMixed();
    }

    private boolean useArray(List<SerializationContext> childContextList) throws XsdDetectorException {
        // multiple siblings with the same name can only be represented as array. This also covers elements the
        // schema can't describe (e.g. content of xs:any), otherwise all but the first sibling would be lost.
        if (childContextList.size() > 1) {
            return true;
        }
        if (SerializerSettings.JsonStructure.SCHEMA_BASED.equals(settings().jsonStructure())) {
            SerializationContext child = childContextList.getFirst();
            // content of xs:any and the children of elements the schema doesn't know are not repeatable
            XsdElementDeclaration parent = child.parentContext().xsdElement();
            return parent != null
                && parent.isRepeatable(XmlExpandedName.of(child.xmlElement()));
        }
        return SerializerSettings.JsonStructure.ENFORCE_ARRAY.equals(settings().jsonStructure());
    }

    private boolean hasPlainText(SerializationContext context) {
        Element element = context.xmlElement();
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
        if (!element.getChildren().isEmpty() || element.hasAttributes()) {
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

    private boolean isSimpleType(SerializationContext context) {
        if (context.xsdElement() == null) {
            // no schema definition available (e.g. content of xs:any) -> the type is unknown
            return false;
        }
        return context.xsdElement().hasSimpleType();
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

    private void handleText(SerializationContext context) throws XsdDetectorException {
        context.json().set(style().textKey(), toJsonValue(context));
    }

    private void handleAttributes(SerializationContext context) throws XsdDetectorException {
        for (Attribute attribute : context.xmlElement().getAttributes()) {
            handleAttribute(context, attribute);
        }
    }

    private void handleAttribute(SerializationContext context, Attribute attribute) throws XsdDetectorException {
        ResolvedAttribute resolved = resolveAttribute(context, attribute);
        final String attributeName = getAttributeName(context, attribute, resolved);
        final String attributeValue = attribute.getValue();
        FixedAttributeHandling fixedAttributeHandling = settings().fixedAttributeHandling();
        if ((FixedAttributeHandling.OMIT_FULLY.equals(fixedAttributeHandling) ||
            FixedAttributeHandling.OMIT_IN_JSON.equals(fixedAttributeHandling))
            && resolved.declaration() != null && resolved.declaration().getFixedValue() != null) {
            return;
        }
        XsdJsonPrimitiveDetector.JsonPrimitive jsonPrimitive = detectJsonPrimitive(attribute, resolved);
        context.json().set(attributeName, toJsonValue(jsonPrimitive, attributeValue.trim(), attributeValue));
    }

    private XsdJsonPrimitiveDetector.JsonPrimitive detectJsonPrimitive(Attribute attribute,
        ResolvedAttribute resolved) throws XsdDetectorException {
        XsdJsonPrimitiveDetector.JsonPrimitive builtIn
            = XsdJsonPrimitiveDetector.detectBuiltInAttribute(XmlExpandedName.of(attribute));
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
        return XsdJsonPrimitiveDetector.detect(resolved.declaration());
    }

    /**
     * Resolves an attribute against the declaration of its element.
     */
    private ResolvedAttribute resolveAttribute(SerializationContext context, Attribute attribute) {
        if (context.isXsAnyContent()) {
            return new ResolvedAttribute(null, true, null);
        }
        if (context.xsdElement() == null) {
            return new ResolvedAttribute(null, false, context.resolveException());
        }
        try {
            return new ResolvedAttribute(
                xsd().resolveAttributeDeclaration(context.xsdElement(), XmlName.of(attribute)), false, null);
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
    private record ResolvedAttribute(XsdAttributeDeclaration declaration, boolean xsAny,
        XsdException resolveException) {
    }

    private void handleMixedContent(SerializationContext context)
        throws XsdDetectorException {
        if (SerializerSettings.MixedContentHandling.UTF_8_ENCODING.equals(settings().mixedContentHandling())) {
            String mixedContentAsString =
                XmlContents.encodeStandaloneContent(context.xmlElement(), settings().normalizeText());
            if (!mixedContentAsString.isEmpty()) {
                context.json().put(style().mixedContentKey(), mixedContentAsString);
            }
            return;
        }
        serializeMixedContent(context);
    }

    private void serializeMixedContent(SerializationContext context)
        throws XsdDetectorException {
        ArrayNode content = MAPPER.createArrayNode();
        List<Content> childContentList = settings().normalizeText()
            ? XmlContents.getNormalizedContent(context.xmlElement()) : context.content();
        for (Content childContent : childContentList) {
            if (childContent instanceof Element childElement) {
                serializeMixedContentElement(context, childElement, content);
            } else if (childContent instanceof Text text) {
                content.add(text.getText());
            }
        }
        context.json().set(style().mixedContentKey(), content);
    }

    private void serializeMixedContentElement(SerializationContext parentContext, Element element, ArrayNode content)
        throws XsdDetectorException {
        SerializationContext context = new SerializationContext(element, parentContext);
        serializeMixedContentElement(context);
        content.add(context.json());
    }

    private void serializeMixedContentElement(SerializationContext context)
        throws XsdDetectorException {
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
        private final ObjectNode json;
        private List<SerializationContext> children;
        private Collection<List<SerializationContext>> groupedChildren;
        private boolean xsAnyContent;
        private XsdException resolveException;
        private final boolean omitElementPrefix;
        private List<Content> content;

        public SerializationContext(Element element) throws XsdDetectorException {
            this(element, null);
        }

        public SerializationContext(Element element, SerializationContext parentContext)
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
         * Resolves the declaration of this element relative to the declaration of the parent element, so each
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
                XmlName name = XmlName.of(xmlElement);
                this.xsdElement = parent == null ? xsd().resolveRootDeclaration(name)
                    : xsd().resolveChildDeclaration(parent.xsdElement, name);
            } catch (XsdAnyException anyException) {
                // this element is content of xs:any
                this.xsAnyContent = true;
            } catch (XsdException exception) {
                // not defined by the schema (invalid document) or ambiguous
                this.resolveException = exception;
            }
        }

        public Element xmlElement() {
            return xmlElement;
        }

        /**
         * @return the elements and texts of the element, see {@link XmlContents#getContent(Element)}
         */
        public List<Content> content() {
            if (content == null) {
                content = XmlContents.getContent(xmlElement);
            }
            return content;
        }

        public boolean hasText() {
            return content().stream().anyMatch(Text.class::isInstance);
        }

        public String text() {
            StringBuilder text = new StringBuilder();
            content().stream().filter(Text.class::isInstance).forEach(child -> text.append(child.getValue()));
            return text.toString();
        }

        public String textNormalized() {
            StringBuilder text = new StringBuilder();
            content().stream().filter(Text.class::isInstance)
                .forEach(child -> text.append(XmlContents.normalize(child.getValue())));
            return text.toString();
        }

        public SerializationContext parentContext() {
            return parent;
        }

        public XsdElementDeclaration xsdElement() {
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
            for (Element childElement : xmlElement.getChildren()) {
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
            return parent != null && prefixConflictDetector.hasElementConflict(parent.xsdElement, xsdElement);
        }

        @Override
        public String toString() {
            return new XMLOutputter(Format.getPrettyFormat()).outputString(xmlElement);
        }
    }

}
