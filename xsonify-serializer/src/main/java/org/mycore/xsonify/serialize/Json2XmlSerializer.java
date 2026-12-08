package org.mycore.xsonify.serialize;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy;
import org.mycore.xsonify.xml.XmlContent;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlElement;
import org.mycore.xsonify.xml.XmlException;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationAncestorStrategy;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationRootStrategy;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationStrategy;
import org.mycore.xsonify.xml.XmlQualifiedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * A serializer that converts JSON objects into XML documents based on the
 * provided {@link SerializerSettings} configuration and {@link SerializerStyle}.
 *
 * <p>To use, create an instance of {@code Json2XmlSerializer} with an {@link Xsd} schema,
 * configure the desired settings, and call {@link #serialize(ObjectNode)} to perform
 * the conversion.</p>
 *
 * <p>Example usage:</p>
 * <pre>{@code
 * Json2XmlSerializer serializer = new Json2XmlSerializer(xsd);
 * XmlDocument xmlDoc = serializer.serialize(jsonObject);
 * }</pre>
 */
public class Json2XmlSerializer extends SerializerBase {

    private XmlName rootName;

    private String rootLocalName;

    private final Map<String, XmlNamespace> defaultNamespaceMap;

    /**
     * Constructs a {@code Json2XmlSerializer} with default settings and style.
     *
     * @param xsd the XML schema definition used for validating the JSON structure.
     * @throws SerializationException if initialization fails due to schema configuration issues.
     */
    public Json2XmlSerializer(Xsd xsd) throws SerializationException {
        this(xsd, new SerializerSettings());
    }

    /**
     * Constructs a {@code Json2XmlSerializer} with specific settings and default style.
     *
     * @param xsd      the XML schema definition used for validating the JSON structure.
     * @param settings the serialization settings to control JSON-to-XML conversion.
     * @throws SerializationException if initialization fails due to schema or settings issues.
     */
    public Json2XmlSerializer(Xsd xsd, SerializerSettings settings) throws SerializationException {
        this(xsd, settings, new SerializerStyle());
    }

    /**
     * Constructs a {@code Json2XmlSerializer} with specific settings and style configuration.
     *
     * @param xsd      the XML schema definition used for validating the JSON structure.
     * @param settings the serialization settings to control JSON-to-XML conversion.
     * @param style    the style configuration for customizing XML output.
     * @throws SerializationException if initialization fails due to schema, settings, or style issues.
     */
    public Json2XmlSerializer(Xsd xsd, SerializerSettings settings, SerializerStyle style)
        throws SerializationException {
        super(xsd, settings, style);
        this.rootName = null;
        this.rootLocalName = null;
        this.defaultNamespaceMap = new LinkedHashMap<>();
    }

    /**
     * Sets the root XML element's name. This overrides any name derived from the JSON structure. This is required if
     * the root name cannot be determined by the XSD structure.
     *
     * @param rootName the root XML element name to set.
     */
    public void setRootName(XmlName rootName) {
        this.rootName = rootName;
        this.rootLocalName = null;
    }

    /**
     * Sets the local name of the root XML element. Its namespace is the one of the global element declaration with
     * this local name, so the caller doesn't need to know it. Like {@link #setRootName(XmlName)}, this overrides any
     * name derived from the JSON structure.
     *
     * @param rootLocalName the local name of the root XML element, e.g. {@code mods}
     */
    public void setRootLocalName(String rootLocalName) {
        this.rootLocalName = rootLocalName;
        this.rootName = null;
    }

    /**
     * Retrieves the local name of the root XML element set by {@link #setRootLocalName(String)}.
     *
     * @return the local name, or {@code null} if not set.
     */
    public String getRootLocalName() {
        return rootLocalName;
    }

    /**
     * Retrieves the root XML element's name.
     *
     * @return the root XML element's {@link XmlName}, or {@code null} if not set.
     */
    public XmlName getRootName() {
        return rootName;
    }

    /**
     * Returns the current namespace mappings, where each prefix is associated with a namespace URI.
     *
     * @return a map of namespace prefixes to {@link XmlNamespace} objects.
     */
    public Map<String, XmlNamespace> getDefaultNamespaceMap() {
        return defaultNamespaceMap;
    }

    /**
     * Sets the namespaces for the serializer using a list of {@link XmlNamespace} objects.
     * This method clears any existing namespaces before adding the new list.
     *
     * @param namespaces a list of {@link XmlNamespace} objects to be used in serialization.
     * @return the current {@code Json2XmlSerializer} instance, for chaining.
     */
    public Json2XmlSerializer setNamespaces(List<XmlNamespace> namespaces) {
        this.defaultNamespaceMap.clear();
        namespaces.forEach(namespace -> this.defaultNamespaceMap.put(namespace.prefix(), namespace));
        return this;
    }

    /**
     * Adds a single namespace to the serializer.
     *
     * @param namespace the {@link XmlNamespace} to add.
     * @return the current {@code Json2XmlSerializer} instance, for chaining.
     */
    public Json2XmlSerializer addNamespace(XmlNamespace namespace) {
        this.defaultNamespaceMap.put(namespace.prefix(), namespace);
        return this;
    }

    /**
     * Serializes a JSON object into an XML document based on the current settings, style and schema.
     *
     * @param jsonObject the JSON object to be serialized into XML.
     * @return an {@link XmlDocument} representing the XML structure.
     * @throws SerializationException if an error occurs during serialization, such as schema mismatches.
     */
    public XmlDocument serialize(ObjectNode jsonObject) throws SerializationException {
        XmlDocument xmlDocument = createXmlDocument(jsonObject);
        optimizeNamespaceDeclaration(xmlDocument);
        return xmlDocument;
    }

    private XmlDocument createXmlDocument(ObjectNode json) throws SerializationException {
        ObjectNode jsonValue = getRootValue(json);
        XmlName xmlName = getRootName();
        SerializationNode jsonNode;
        XsdElementDeclaration xsdElement;
        SerializationContext context;
        if (xmlName != null) {
            jsonNode = toJsonNode(xmlName.qualifiedName().toString(), jsonValue);
            xsdElement = xsd().getGlobalElementDeclaration(xmlName.expandedName());
            if (xsdElement == null) {
                throw new SerializationException("Unable to find root node '" + xmlName + "' in xsd definition");
            }
            context = new SerializationContext(null, xsdElement, jsonNode);
        } else {
            String jsonKey = rootLocalName != null ? rootLocalName : getRootName(json);
            jsonNode = toJsonNode(jsonKey, jsonValue);
            String localName = XmlQualifiedName.of(jsonKey).localName();
            List<XsdElementDeclaration> candidates = xsd().getGlobalElementDeclarations(localName);
            if (candidates.isEmpty()) {
                throw new SerializationException("Unable to find root node '" + localName + "' in xsd definition");
            }
            xsdElement = getXsdElement(jsonNode, null, candidates);
            if (xsdElement == null) {
                throw new SerializationException("Root node '" + jsonKey + "' is declared in more than one "
                    + "namespace. Use setRootName() with the namespace.");
            }
            context = new SerializationContext(null, xsdElement, jsonNode);
            xmlName = getName(context);
        }
        return createXmlDocument(xmlName, context);
    }

    private XmlDocument createXmlDocument(XmlName rootName, SerializationContext context)
        throws SerializationException {
        XmlDocument xmlDocument = new XmlDocument();
        XmlElement rootElement = new XmlElement(rootName, xmlDocument);
        context.setElement(rootElement);
        xmlDocument.setRoot(rootElement);
        handleObject(context);
        return xmlDocument;
    }

    private void optimizeNamespaceDeclaration(XmlDocument xmlDocument) throws SerializationException {
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        if (NamespaceDeclaration.ADD.equals(namespaceDeclaration)) {
            // no need to optimize, namespace information comes from the json source, and we will keep it that way
            return;
        }
        AdditionalNamespaceDeclarationStrategy strategySetting = settings().additionalNamespaceDeclarationStrategy();
        if (AdditionalNamespaceDeclarationStrategy.NONE.equals(strategySetting)) {
            // no need to optimize
            return;
        }
        // choose between MOVE_TO_ROOT and MOVE_TO_ANCESTOR
        XmlNamespaceDeclarationStrategy strategy
            = AdditionalNamespaceDeclarationStrategy.MOVE_TO_ROOT.equals(strategySetting)
                ? new XmlNamespaceDeclarationRootStrategy() : new XmlNamespaceDeclarationAncestorStrategy();
        try {
            strategy.apply(xmlDocument);
        } catch (XmlException e) {
            throw new SerializationException("Unable to apply namespace declaration strategy to xml document", e);
        }
    }

    private void serializeElement(String jsonKey, JsonNode jsonValue, SerializationContext parentContext)
        throws SerializationException {
        if (jsonValue.isArray()) {
            serializeArray(jsonKey, (ArrayNode) jsonValue, parentContext);
        } else if (jsonValue.isObject()) {
            SerializationNode serializationNode = toJsonNode(jsonKey, (ObjectNode) jsonValue);
            serializeNode(jsonKey, serializationNode, parentContext);
        } else if (jsonValue.isValueNode()) {
            SerializationNode serializationNode = new SerializationNode(jsonKey);
            serializationNode.text = jsonValue.asText();
            serializeNode(jsonKey, serializationNode, parentContext);
        } else {
            throw new SerializationException("Unable to serialize '" + jsonKey + "'.");
        }
    }

    private void serializeNode(String jsonKey, SerializationNode serializationNode, SerializationContext parentContext)
        throws SerializationException {
        XsdElementDeclaration xsdNode = getXsdElement(jsonKey, serializationNode, parentContext);
        SerializationContext context = new SerializationContext(parentContext, xsdNode, serializationNode);
        XmlName name = getName(context);
        context.setElement(new XmlElement(name, parentContext.getDocument()));
        parentContext.children().add(context);
        handleObject(context);
    }

    private void serializeArray(String jsonKey, ArrayNode jsonArray, SerializationContext parentContext)
        throws SerializationException {
        for (JsonNode childJson : jsonArray) {
            serializeElement(jsonKey, childJson, parentContext);
        }
    }

    private void serializeMixedContent(JsonNode mixedContent, SerializationContext parentContext)
        throws SerializationException {
        XmlElement parentElement = parentContext.element();
        if (mixedContent.isValueNode()) {
            String contentAsString = mixedContent.asText();
            try {
                List<XmlContent> xmlContentList = XmlElement.decodeContent(contentAsString, StandardCharsets.UTF_8,
                    parentElement.getNamespacesInScope().values());
                xmlContentList.forEach(parentElement::add);
            } catch (Exception exc) {
                throw new SerializationException("Unable to serialize mixed content: " + contentAsString, exc);
            }
        } else if (mixedContent.isArray()) {
            serializeMixedContent((ArrayNode) mixedContent, parentContext);
        } else {
            throw new SerializationException("Unable to serialize mixed content: " + mixedContent);
        }
    }

    private void serializeMixedContent(ArrayNode mixedContentArray, SerializationContext parentContext)
        throws SerializationException {
        XmlElement parentElement = parentContext.element();
        for (JsonNode mixedContent : mixedContentArray) {
            if (mixedContent.isValueNode()) {
                parentElement.addText(mixedContent.asText());
            } else if (mixedContent.isObject()) {
                serializeMixedContent((ObjectNode) mixedContent, parentContext);
            }
        }
    }

    private void serializeMixedContent(ObjectNode jsonValue, SerializationContext parentContext)
        throws SerializationException {
        String jsonKey = jsonValue.get(style().mixedContentElementNameKey()).asText();
        serializeElement(jsonKey, jsonValue, parentContext);
    }

    private SerializationNode toJsonNode(String jsonKey, ObjectNode jsonObject) {
        SerializationNode serializationNode = new SerializationNode(jsonKey);
        for (Map.Entry<String, JsonNode> entry : jsonObject.properties()) {
            if (entry.getKey().startsWith(style().xmlnsPrefix())) {
                XmlNamespace namespace = getNamespace(entry.getKey(), entry.getValue());
                serializationNode.namespaces.put(namespace.prefix(), namespace);
            } else if (entry.getKey().startsWith(style().attributePrefix())) {
                String attributeName = entry.getKey().substring(style().attributePrefix().length());
                serializationNode.attributes.put(attributeName, entry.getValue().asText());
            } else if (entry.getKey().equals(style().textKey())) {
                serializationNode.text = entry.getValue().asText();
            } else if (entry.getKey().equals(style().mixedContentKey())) {
                serializationNode.mixedContent = entry.getValue();
            } else if (entry.getKey().equals(style().indexKey())) {
                serializationNode.index = entry.getValue().asInt();
            } else if (entry.getKey().equals(style().orderKey())) {
                if (entry.getValue().isArray()) {
                    List<String> order = new ArrayList<>();
                    entry.getValue().forEach(name -> order.add(name.asText()));
                    serializationNode.order = order;
                }
            } else {
                serializationNode.children.put(entry.getKey(), entry.getValue());
            }
        }
        return serializationNode;
    }

    private void handleObject(SerializationContext context) throws SerializationException {
        // add element to parent
        XmlElement parentElement = context.getParentElement();
        if (parentElement != null) {
            parentElement.addElement(context.element);
        }

        // namespaces & attributes & text
        handleAdditionalNamespaces(context);
        handleAttributes(context);
        handleText(context);

        // mixed content
        JsonNode mixedContent = context.jsonNode().getMixedContent();
        if (mixedContent != null) {
            serializeMixedContent(mixedContent, context);
            return;
        }

        // children
        handleChildren(context);
    }

    private void handleAdditionalNamespaces(SerializationContext context) {
        XmlElement element = context.element();
        String currentNamespacePrefix = element.getNamespace().prefix();
        String currentNamespaceUri = element.getNamespace().uri();
        context.jsonNode().getNamespaces().forEach((prefix, namespace) -> {
            if (prefix.equals(currentNamespacePrefix)) {
                return;
            }
            if (prefix.isEmpty() && namespace.uri().equals(currentNamespaceUri)) {
                return;
            }
            element.setAdditionalNamespace(namespace);
        });
    }

    private void handleAttributes(SerializationContext context) throws SerializationException {
        // fixed attributes
        XsdElementDeclaration xsdElement = context.xsdElement();
        if (FixedAttributeHandling.OMIT_IN_JSON.equals(settings().fixedAttributeHandling()) && xsdElement != null) {
            for (XsdAttributeDeclaration attribute : xsdElement.getAttributes()) {
                String fixedValue = attribute.getFixedValue();
                if (fixedValue == null) {
                    continue;
                }
                // set directly: the local name alone may match another attribute
                context.element().setAttribute(attribute.getLocalName(), fixedValue,
                    getAttributeNamespace(attribute, context));
            }
        }
        // json attributes
        for (Map.Entry<String, String> entry : context.jsonNode().getAttributes().entrySet()) {
            String name = entry.getKey();
            String value = entry.getValue();
            handleAttribute(context, name, value);
        }
    }

    private void handleAttribute(SerializationContext context, String attributeName, String attributeValue)
        throws SerializationException {
        XmlElement element = context.element();
        // handle attributes with prefix
        if (attributeName.contains(":")) {
            String[] split = attributeName.split(":");
            String prefix = split[0];
            String localName = split[1];
            XmlNamespace namespace = getNamespace(context, prefix, localName);
            if (namespace == null) {
                throw new SerializationException(
                    "Undeclared attribute '" + prefix + "' namespace prefix found. Please add" +
                        " the prefix to the namespace map. Otherwise serialisation is not possible.");
            }
            element.setAttribute(localName, attributeValue, namespace);
            return;
        }
        // handle xs:any attributes
        if (context.xsdElement() == null) {
            element.setAttribute(attributeName, attributeValue, XmlNamespace.EMPTY);
            return;
        }
        XsdAttributeDeclaration attributeNode = getAttributeNode(context, attributeName);
        element.setAttribute(attributeName, attributeValue, getAttributeNamespace(attributeNode, context));
    }

    /**
     * Returns the namespace of an attribute: empty if the attribute is unqualified, otherwise its namespace with a
     * prefix (an attribute can't use the default namespace).
     *
     * @param attribute the attribute declaration
     * @param context   the context of the element of the attribute
     * @return the namespace of the attribute
     */
    private XmlNamespace getAttributeNamespace(XsdAttributeDeclaration attribute, SerializationContext context) {
        String uri = attribute.getUri();
        // an unqualified attribute has no namespace
        if (uri == null || uri.isEmpty()) {
            return XmlNamespace.EMPTY;
        }
        if (XmlNamespace.XML.uri().equals(uri)) {
            return XmlNamespace.XML;
        }
        Map<String, XmlNamespace> namespacesInScope = context.element().getNamespacesInScope();
        // a prefix in scope first, then the namespace map, then the schema (expensive, so only if needed)
        List<Supplier<Stream<XmlNamespace>>> sources = List.of(
            () -> namespacesInScope.values().stream(),
            () -> defaultNamespaceMap.values().stream(),
            () -> xsd().collectNamespaces().values().stream().flatMap(Set::stream));
        for (Supplier<Stream<XmlNamespace>> source : sources) {
            XmlNamespace namespace = source.get()
                .filter(candidate -> uri.equals(candidate.uri()) && !candidate.prefix().isEmpty())
                // the prefix must not be bound to another namespace already
                .filter(candidate -> {
                    XmlNamespace inScope = namespacesInScope.get(candidate.prefix());
                    return inScope == null || uri.equals(inScope.uri());
                })
                .findFirst()
                .orElse(null);
            if (namespace != null) {
                return namespace;
            }
        }
        // no prefix known: generate one which isn't in use
        int i = 0;
        while (namespacesInScope.containsKey("ns" + i)) {
            i++;
        }
        return new XmlNamespace("ns" + i, uri);
    }

    /**
     * Returns the declaration of an attribute without prefix. If the element has several attributes with this local
     * name, the unqualified one (or one in the namespace of the element) is chosen.
     */
    private XsdAttributeDeclaration getAttributeNode(SerializationContext context, String attributeName)
        throws SerializationException {
        XmlElement element = context.element();
        String elementNamespaceUri = element.getNamespace().uri();
        // get xsd attribute nodes -> in best case there should be only one
        List<XsdAttributeDeclaration> attributeNodes = context.xsdElement().getAttributes().stream()
            .filter(attributeNode -> attributeNode.getLocalName().equals(attributeName))
            .toList();
        if (attributeNodes.size() > 1) {
            // a name without prefix is the unqualified attribute
            List<XsdAttributeDeclaration> unqualified = attributeNodes.stream()
                .filter(attributeNode -> attributeNode.getUri().isEmpty())
                .toList();
            attributeNodes = !unqualified.isEmpty() ? unqualified : attributeNodes.stream()
                .filter(attributeNode -> elementNamespaceUri.equals(attributeNode.getUri()))
                .toList();
        }
        if (attributeNodes.size() > 1) {
            throw new SerializationException(
                "Multiple XSD attribute definitions found for '" + attributeName + "' in '" +
                    element.getName() + "'. Unable to determine which one to choose: " + attributeNodes.stream()
                        .map(XsdAttributeDeclaration::getName)
                        .map(XmlExpandedName::toString)
                        .collect(Collectors.joining(",")));
        }
        if (attributeNodes.isEmpty()) {
            throw new SerializationException("Invalid '" + attributeName + "' attribute found in " + element.getName());
        }
        return attributeNodes.getFirst();
    }

    private void handleText(SerializationContext context) {
        XmlElement element = context.element();
        SerializationNode serializationNode = context.jsonNode();
        // an empty text ("" in json, e.g. for <a/> with PlainTextHandling.SIMPLIFY_IF_POSSIBLE) adds no text node
        if (serializationNode.getText() != null && !serializationNode.getText().isEmpty()) {
            element.setText(serializationNode.getText());
        }
    }

    private void handleChildren(SerializationContext context) throws SerializationException {
        for (Map.Entry<String, JsonNode> child : context.jsonNode().getChildren().entrySet()) {
            serializeElement(child.getKey(), child.getValue(), context);
        }
        List<String> order = context.jsonNode().getOrder();
        if (order != null) {
            sortChildren(context, sortByOrder(context.children(), order));
            return;
        }
        // json of xsonify 1.1: each child has its position in the parent
        boolean sortByIndex = context.children().stream()
            .map(SerializationContext::jsonNode)
            .map(SerializationNode::getIndex)
            .anyMatch(Objects::nonNull);
        if (sortByIndex) {
            List<SerializationContext> childContextList = new ArrayList<>(context.children());
            childContextList.sort(Comparator.comparing(c -> c.jsonNode().index,
                Comparator.nullsLast(Comparator.naturalOrder())));
            sortChildren(context, childContextList);
        }
    }

    /**
     * Sorts the children by the names in the order list. The order list is applied leniently, so a client can edit
     * the json without updating it: names without a remaining child are skipped, and children not referenced by
     * the order list are appended in json order.
     */
    private static List<SerializationContext> sortByOrder(List<SerializationContext> children, List<String> order) {
        Map<String, Deque<SerializationContext>> childrenByName = new LinkedHashMap<>();
        for (SerializationContext child : children) {
            childrenByName.computeIfAbsent(child.jsonNode().getJsonKey(), name -> new ArrayDeque<>()).add(child);
        }
        List<SerializationContext> sorted = new ArrayList<>(children.size());
        for (String name : order) {
            Deque<SerializationContext> sameName = childrenByName.get(name);
            if (sameName != null && !sameName.isEmpty()) {
                sorted.add(sameName.poll());
            }
        }
        childrenByName.values().forEach(sorted::addAll);
        return sorted;
    }

    private static void sortChildren(SerializationContext context, List<SerializationContext> sorted) {
        context.children().clear();
        context.children().addAll(sorted);
        context.element().sort(sorted.stream().map(SerializationContext::element).toList());
    }

    /**
     * Searches the namespace map and the context for a namespace based on the given uri.
     * TODO: be aware that this uses getInheritedNamespaces() if xmlElement. If switched to retain order of elements
     *  using the context nodes, this will not work! Have to go through the context instead of the elements.
     *
     * @param context current context
     * @param uri     uri of the namespace
     * @return namespace or null
     */
    private XmlNamespace getNamespaceForUri(String uri, SerializationContext context) {
        if (uri == null || uri.isEmpty()) {
            return XmlNamespace.EMPTY;
        }
        // check preset
        XmlNamespace namespace = getDefaultNamespaceMap().values().stream()
            .filter(xmlNamespace -> xmlNamespace.uri().equals(uri))
            .findFirst()
            .orElse(null);
        if (namespace != null) {
            return namespace;
        }
        // check parent elements with same uri
        XmlElement parentElement = context.getParentElement();
        if (parentElement != null) {
            namespace = parentElement.getNamespacesInScope().values().stream()
                .filter(ns -> uri.equals(ns.uri()))
                .findFirst()
                .orElse(null);
            if (namespace != null) {
                return namespace;
            }
        }
        return new XmlNamespace(XmlNamespace.EMPTY.prefix(), uri);
    }

    /**
     * Gets the root name for the given json object.
     * <ul>
     *     <li>if omitRootElement() is set to false, the first entry is taken as root</li>
     * </ul>
     *
     * @param rootJson the json root object
     * @return the name of the root
     * @throws SerializationException if neither the root name is set manually, nor omitRootElement is set to false
     */
    public String getRootName(ObjectNode rootJson) throws SerializationException {
        // root name is not determinable
        if (settings().omitRootElement()) {
            throw new SerializationException("Cannot determine xml root name. Either use 'setRootName()' manually, " +
                "or provide a json where the settings 'omitRootElement()' is set to false.");
        }
        // root name is defined in the first json object of the given root json
        Set<Map.Entry<String, JsonNode>> entries = rootJson.properties();
        if (entries.isEmpty()) {
            throw new SerializationException(rootJson + " doesn't have a root node");
        }
        Map.Entry<String, JsonNode> rootEntry = entries.iterator().next();
        JsonNode rootElement = rootEntry.getValue();
        if (!rootElement.isObject()) {
            throw new SerializationException("root '" + rootEntry.getKey() +
                "' should be an object {} but is " + rootElement);
        }
        return rootEntry.getKey();
    }

    private XmlName getName(SerializationContext context) throws SerializationException {
        Objects.requireNonNull(context);
        XmlNamespace namespace = getNamespace(context);
        XmlQualifiedName serializedName = context.serializationNode.getName();
        return new XmlName(serializedName.localName(), namespace != null ? namespace : XmlNamespace.EMPTY);
    }

    private ObjectNode getRootValue(ObjectNode json) {
        return settings().omitRootElement() ? json : (ObjectNode) json.iterator().next();
    }

    private XsdElementDeclaration getXsdElement(String jsonKey, SerializationNode serializationNode,
        SerializationContext parentContext)
        throws SerializationException {
        String localName = XmlQualifiedName.of(jsonKey).localName();
        // xs:any check
        if (parentContext.xsdElement() == null) {
            return null;
        }
        // collect
        List<XsdElementDeclaration> candidates = parentContext.xsdElement().getChildElements().stream()
            .filter(xsdChildNode -> xsdChildNode.getLocalName().equals(localName))
            .toList();
        if (candidates.isEmpty()) {
            // in case the parent element has a xs:any element
            if (parentContext.xsdElement().hasAny()) {
                return null;
            }
            // not found -> can't recover from this
            throw new SerializationException("'" + localName + "' is not a valid child of '" +
                parentContext.xsdElement().getLocalName() + "'.");
        }
        XsdElementDeclaration xsdElement = getXsdElement(serializationNode, parentContext, candidates);
        if (xsdElement == null) {
            throw new SerializationException("Multiple element definitions of '" + localName + "' found in " +
                parentContext.xsdElement().getLocalName() + ". Getting the element declaration is therefore " +
                "ambiguous.");
        }
        return xsdElement;
    }

    private XsdElementDeclaration getXsdElement(SerializationNode serializationNode,
        SerializationContext parentContext, List<XsdElementDeclaration> candidates) {
        XsdElementDeclaration first = candidates.getFirst();
        if (candidates.size() == 1) {
            return first;
        }
        // the same element declared more than once in the content model: the first one if they have the same type,
        // like resolveChildDeclaration of the xsd, otherwise ambiguous
        if (candidates.stream().allMatch(candidate -> first.getName().equals(candidate.getName()))) {
            return candidates.stream().allMatch(first::hasSameType) ? first : null;
        }
        String prefix = serializationNode.getName().prefix();
        XmlNamespace namespace = getNamespaceForPrefix(prefix, serializationNode, parentContext);
        if (namespace == null) {
            namespace = getNamespaceFromXsd(prefix);
        }
        if (namespace != null) {
            XmlNamespace finalNamespace = namespace;
            return candidates.stream()
                .filter(xsdNode -> xsdNode.getUri().equals(finalNamespace.uri()))
                .findFirst()
                .orElse(null);
        }
        return null;
    }

    private XmlNamespace getNamespace(SerializationContext context) throws SerializationException {
        // XS:ANY
        if (context.isChildOfXsAny()) {
            return getNamespaceForXsAny(context);
        }
        // URI
        String uri = XmlNamespace.EMPTY.uri();
        if (context.xsdElement != null) {
            uri = context.xsdElement.getUri();
        }
        // PREFIX
        XmlQualifiedName serializedName = context.serializationNode.getName();
        boolean prefixesRetained = settings().elementPrefixHandling().equals(PrefixHandling.RETAIN_ORIGINAL);
        if (prefixesRetained) {
            String prefix = serializedName.prefix();
            return new XmlNamespace(prefix, uri);
        }
        return getNamespaceForUri(uri, context);
    }

    private XmlNamespace getNamespaceForXsAny(SerializationContext context) throws SerializationException {
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        // HANDLE OMITTED NAMESPACES
        if (NamespaceDeclaration.OMIT.equals(namespaceDeclaration)) {
            XsAnyNamespaceStrategy xsAnyNamespaceStrategy = settings().xsAnyNamespaceStrategy();
            if (XsAnyNamespaceStrategy.USE_EMPTY.equals(xsAnyNamespaceStrategy)) {
                return XmlNamespace.EMPTY;
            } else {
                XmlElement parentElement = context.getParentElement();
                if (parentElement != null) {
                    return parentElement.getNamespace();
                }
                throw new SerializationException(
                    "Try to get namespace from xml parent, but parent does not exist for json node: "
                        + context.jsonNode().name);
            }
        }
        // HANDLE AVAILABLE NAMESPACES
        // resolve the prefix like an xml parser does: own declaration first, then the namespaces in scope
        String prefix = context.jsonNode().getName().prefix();
        XmlNamespace namespace = context.jsonNode().getNamespaces().get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // the topmost element of xs:any content without namespace declaration has no namespace, xml2json declares
        // inherited namespaces explicitly
        boolean xsAnyContentRoot = context.parentContext() == null || context.parentContext().xsdElement() != null;
        if (prefix.isEmpty() && xsAnyContentRoot) {
            return XmlNamespace.EMPTY;
        }
        XmlElement parentElement = context.getParentElement();
        if (parentElement != null) {
            namespace = parentElement.getNamespacesInScope().get(prefix);
            if (namespace != null) {
                return namespace;
            }
        }
        namespace = getDefaultNamespaceMap().get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // empty, xml or xmlns prefix, null if the prefix is not declared
        return XmlNamespace.getDefaultNamespace(prefix);
    }

    private XmlNamespace getNamespaceForPrefix(String prefix, SerializationNode serializationNode,
        SerializationContext parentContext) {
        // namespace is set
        XmlNamespace namespace = getDefaultNamespaceMap().get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // check namespace json object itself
        if (!NamespaceDeclaration.OMIT.equals(settings().namespaceDeclaration())) {
            namespace = serializationNode.getNamespaces().get(prefix);
            if (namespace != null) {
                return namespace;
            }
        }
        // check parent element
        XmlElement parentElement = parentContext != null ? parentContext.element : null;
        if (parentElement != null) {
            namespace = parentElement.getNamespace(prefix);
            return namespace;
        }
        return null;
    }

    private XmlNamespace getNamespaceFromXsd(String prefix) {
        Set<XmlNamespace> xmlNamespaces = xsd().collectNamespaces(prefix);
        if (xmlNamespaces != null && xmlNamespaces.size() == 1) {
            return xmlNamespaces.iterator().next();
        }
        return null;
    }

    private XmlNamespace getNamespace(String jsonKey, JsonNode jsonNode) {
        String prefix
            = style().xmlnsPrefix().equals(jsonKey) ? "" : jsonKey.substring(style().xmlnsPrefix().length() + 1);
        String uri = jsonNode.asText();
        return new XmlNamespace(prefix, uri);
    }

    /**
     * Returns the namespace of a prefixed attribute.
     *
     * @param context   the context of the element of the attribute
     * @param prefix    the prefix of the attribute
     * @param localName the local name of the attribute
     * @return the namespace, or null if the prefix can't be resolved
     */
    private XmlNamespace getNamespace(SerializationContext context, String prefix, String localName) {
        // check namespace of element
        XmlElement element = context.element();
        XmlNamespace namespace = element.getNamespace(prefix);
        if (namespace != null) {
            return namespace;
        }
        // check predefined namespaces
        namespace = defaultNamespaceMap.get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // check xsd: the schema documents bind the prefix to the namespace of an attribute declaration with this
        // local name (they may bind it to other namespaces as well)
        Set<XmlNamespace> schemaNamespaces = xsd().collectNamespaces(prefix);
        if (schemaNamespaces == null) {
            return null;
        }
        if (context.xsdElement() == null) {
            // content of xs:any: the prefix as the schema documents declare it, if it is unique
            return getNamespaceFromXsd(prefix);
        }
        List<String> uris = context.xsdElement().getAttributes().stream()
            .filter(attribute -> attribute.getLocalName().equals(localName) && !attribute.getUri().isEmpty())
            .map(XsdAttributeDeclaration::getUri)
            .filter(uri -> schemaNamespaces.stream().anyMatch(schemaNamespace -> schemaNamespace.uri().equals(uri)))
            .distinct()
            .toList();
        if (uris.size() == 1) {
            return new XmlNamespace(prefix, uris.get(0));
        }
        // not declared (e.g. xs:anyAttribute): the prefix as the schema documents declare it, if it is unique
        return getNamespaceFromXsd(prefix);
    }

    private static final class SerializationContext {

        private final SerializationContext parentContext;
        private final XsdElementDeclaration xsdElement;
        private final SerializationNode serializationNode;
        private final List<SerializationContext> children;
        private XmlElement element;

        private SerializationContext(SerializationContext parentContext, XsdElementDeclaration xsdElement,
            SerializationNode serializationNode) {
            this.parentContext = parentContext;
            this.xsdElement = xsdElement;
            this.serializationNode = serializationNode;
            this.children = new ArrayList<>();
        }

        public void setElement(XmlElement element) {
            this.element = element;
        }

        public XmlDocument getDocument() {
            return this.element != null ? element.getDocument() : null;
        }

        public XmlElement getParentElement() {
            return parentContext != null ? parentContext.element() : null;
        }

        @Override
        public String toString() {
            return serializationNode.name.toString();
        }

        public SerializationContext parentContext() {
            return parentContext;
        }

        public XmlElement element() {
            return element;
        }

        public XsdElementDeclaration xsdElement() {
            return xsdElement;
        }

        public SerializationNode jsonNode() {
            return serializationNode;
        }

        public List<SerializationContext> children() {
            return children;
        }

        public boolean isChildOfXsAny() {
            if (xsdElement != null) {
                return false;
            }
            SerializationContext parentContext = parentContext();
            while (parentContext != null) {
                if (parentContext.xsdElement != null) {
                    return parentContext.xsdElement.hasAny();
                }
                parentContext = parentContext.parentContext();
            }
            return false;
        }

    }

    private static class SerializationNode {

        private final String jsonKey;
        private final XmlQualifiedName name;
        private String text;
        private JsonNode mixedContent;
        private Integer index;
        private List<String> order;
        private final Map<String, JsonNode> children;
        private final Map<String, XmlNamespace> namespaces;
        private final Map<String, String> attributes;

        public SerializationNode(String name) {
            this.jsonKey = name;
            this.name = XmlQualifiedName.of(name);
            this.children = new LinkedHashMap<>();
            this.namespaces = new LinkedHashMap<>();
            this.attributes = new LinkedHashMap<>();
            this.text = null;
            this.mixedContent = null;
            this.index = null;
        }

        public XmlQualifiedName getName() {
            return name;
        }

        public Map<String, JsonNode> getChildren() {
            return children;
        }

        public Map<String, XmlNamespace> getNamespaces() {
            return namespaces;
        }

        public Map<String, String> getAttributes() {
            return attributes;
        }

        public String getText() {
            return text;
        }

        public JsonNode getMixedContent() {
            return mixedContent;
        }

        public Integer getIndex() {
            return index;
        }

        public List<String> getOrder() {
            return order;
        }

        public String getJsonKey() {
            return jsonKey;
        }

    }

}
