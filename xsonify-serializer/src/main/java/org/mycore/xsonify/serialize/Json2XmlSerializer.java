package org.mycore.xsonify.serialize;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.filter.Filters;
import org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy;
import org.mycore.xsonify.xml.XmlContents;
import org.mycore.xsonify.xml.XmlException;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationAncestorStrategy;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationRootStrategy;
import org.mycore.xsonify.xml.XmlNamespaceDeclarationStrategy;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xml.XmlQualifiedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Converts JSON objects to JDOM documents using an XML schema.
 * When {@link SerializerSettings#omitRootElement()} is enabled, supply the root through {@link Options}.
 * Instances can be shared across threads.
 */
public final class Json2XmlSerializer extends SerializerBase {

    private final Options options;

    /** Creates a serializer with the default settings and style. */
    public Json2XmlSerializer(Xsd xsd, Options options) {
        this(xsd, new SerializerSettings(), options);
    }

    /** Creates a serializer with the given settings and the default style. */
    public Json2XmlSerializer(Xsd xsd, SerializerSettings settings, Options options) {
        this(xsd, settings, new SerializerStyle(), options);
    }

    /**
     * Creates a serializer with the given schema, settings, style, and XML output options.
     */
    public Json2XmlSerializer(Xsd xsd, SerializerSettings settings, SerializerStyle style, Options options) {
        super(xsd, settings, style);
        this.options = Objects.requireNonNull(options);
    }

    /**
     * Selects how to determine the root element and supplies default namespace mappings.
     * Namespaces are copied in list order. If a prefix is supplied more than once, its last binding wins.
     */
    public static final class Options {

        private final XmlName rootName;

        private final String rootLocalName;

        private final Map<String, Namespace> namespaces;

        private Options(XmlName rootName, String rootLocalName, List<Namespace> namespaces) {
            this.rootName = rootName;
            this.rootLocalName = rootLocalName;
            Map<String, Namespace> byPrefix = new LinkedHashMap<>();
            namespaces.forEach(namespace -> byPrefix.put(namespace.getPrefix(), namespace));
            this.namespaces = Collections.unmodifiableMap(byPrefix);
        }

        /** Reads the root name from the JSON wrapper. */
        public static Options inferRoot(List<Namespace> namespaces) {
            return new Options(null, null, namespaces);
        }

        /** Uses the supplied root name, including its namespace. */
        public static Options withRootName(XmlName rootName, List<Namespace> namespaces) {
            return new Options(Objects.requireNonNull(rootName), null, namespaces);
        }

        /** Resolves the supplied local root name against the schema and namespace mappings. */
        public static Options withRootLocalName(String localName, List<Namespace> namespaces) {
            return new Options(null, Objects.requireNonNull(localName), namespaces);
        }
    }

    /**
     * Serializes a JSON object into an XML document based on the current settings, style and schema.
     *
     * @param jsonObject the JSON object to be serialized into XML.
     * @return a {@link Document} representing the XML structure.
     * @throws SerializationException if an error occurs during serialization, such as schema mismatches, or if the
     *                                json can't be represented as XML (e.g. a prefix bound to two namespaces on one
     *                                element)
     */
    public Document serialize(ObjectNode jsonObject) throws SerializationException {
        try {
            Document document = createXmlDocument(jsonObject);
            optimizeNamespaceDeclaration(document);
            return document;
        } catch (IllegalArgumentException invalidXml) {
            // JDOM: IllegalAddException, IllegalNameException, IllegalDataException
            throw new SerializationException("Unable to create xml: " + invalidXml.getMessage(), invalidXml);
        }
    }

    private Document createXmlDocument(ObjectNode json) throws SerializationException {
        Map.Entry<String, JsonNode> wrapper = settings().omitRootElement() ? null : getRootEntry(json);
        ObjectNode jsonValue = wrapper == null ? json : (ObjectNode) wrapper.getValue();
        XmlName xmlName = options.rootName;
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
            String jsonKey = options.rootLocalName;
            if (jsonKey == null) {
                if (wrapper == null) {
                    throw new SerializationException("Cannot determine the XML root name. Configure a root name or "
                        + "provide JSON with a root wrapper and set omitRootElement to false.");
                }
                jsonKey = wrapper.getKey();
            }
            jsonNode = toJsonNode(jsonKey, jsonValue);
            String localName = XmlQualifiedName.of(jsonKey).localName();
            List<XsdElementDeclaration> candidates = xsd().getGlobalElementDeclarations(localName);
            if (candidates.isEmpty()) {
                throw new SerializationException("Unable to find root node '" + localName + "' in xsd definition");
            }
            xsdElement = getXsdElement(jsonNode, null, candidates);
            if (xsdElement == null) {
                throw new SerializationException("Root node '" + jsonKey + "' is declared in more than one "
                    + "namespace. Configure an explicit root name with its namespace.");
            }
            context = new SerializationContext(null, xsdElement, jsonNode);
            xmlName = getName(context);
        }
        return createXmlDocument(xmlName, context);
    }

    private Document createXmlDocument(XmlName rootName, SerializationContext context)
        throws SerializationException {
        Element rootElement = new Element(rootName.local(), rootName.namespace());
        Document document = new Document(rootElement);
        context.setElement(rootElement);
        handleObject(context);
        return document;
    }

    private void optimizeNamespaceDeclaration(Document document) throws SerializationException {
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
            strategy.apply(document);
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
        context.setElement(new Element(name.local(), name.namespace()));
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
        Element parentElement = parentContext.element();
        if (mixedContent.isValueNode()) {
            String contentAsString = mixedContent.asText();
            try {
                List<Content> contentList
                    = XmlContents.decodeContent(contentAsString, parentElement.getNamespacesInScope());
                parentElement.addContent(contentList);
            } catch (XmlException exc) {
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
        Element parentElement = parentContext.element();
        for (JsonNode mixedContent : mixedContentArray) {
            if (mixedContent.isValueNode()) {
                parentElement.addContent(new Text(mixedContent.asText()));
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
                Namespace namespace = getNamespace(entry.getKey(), entry.getValue());
                serializationNode.namespaces.put(namespace.getPrefix(), namespace);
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
        Element parentElement = context.getParentElement();
        if (parentElement != null) {
            parentElement.addContent(context.element);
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
        Element element = context.element();
        String currentNamespacePrefix = element.getNamespacePrefix();
        String currentNamespaceUri = element.getNamespaceURI();
        context.jsonNode().getNamespaces().forEach((prefix, namespace) -> {
            if (prefix.equals(currentNamespacePrefix)) {
                return;
            }
            if (prefix.isEmpty() && namespace.getURI().equals(currentNamespaceUri)) {
                return;
            }
            // An explicit xmlns="" resets the inherited default namespace.
            if (!prefix.isEmpty() && XmlNamespaces.isDefaultNamespace(namespace)) {
                return;
            }
            element.addNamespaceDeclaration(namespace);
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
        Element element = context.element();
        // handle attributes with prefix
        if (attributeName.contains(":")) {
            String[] split = attributeName.split(":");
            String prefix = split[0];
            String localName = split[1];
            Namespace namespace = getNamespace(context, prefix, localName);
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
            element.setAttribute(attributeName, attributeValue, Namespace.NO_NAMESPACE);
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
    private Namespace getAttributeNamespace(XsdAttributeDeclaration attribute, SerializationContext context) {
        String uri = attribute.getUri();
        // an unqualified attribute has no namespace
        if (uri == null || uri.isEmpty()) {
            return Namespace.NO_NAMESPACE;
        }
        if (Namespace.XML_NAMESPACE.getURI().equals(uri)) {
            return Namespace.XML_NAMESPACE;
        }
        Map<String, Namespace> namespacesInScope = XmlNamespaces.getNamespacesInScope(context.element());
        // a prefix in scope first, then the namespace map, then the schema (expensive, so only if needed)
        List<Supplier<Stream<Namespace>>> sources = List.of(
            () -> namespacesInScope.values().stream(),
            () -> options.namespaces.values().stream(),
            () -> xsd().collectNamespaces().values().stream().flatMap(Set::stream));
        for (Supplier<Stream<Namespace>> source : sources) {
            Namespace namespace = source.get()
                .filter(candidate -> uri.equals(candidate.getURI()) && !candidate.getPrefix().isEmpty())
                // the prefix must not be bound to another namespace already
                .filter(candidate -> {
                    Namespace inScope = namespacesInScope.get(candidate.getPrefix());
                    return inScope == null || uri.equals(inScope.getURI());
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
        return Namespace.getNamespace("ns" + i, uri);
    }

    /**
     * Returns the declaration of an attribute without prefix. If the element has several attributes with this local
     * name, the unqualified one (or one in the namespace of the element) is chosen.
     */
    private XsdAttributeDeclaration getAttributeNode(SerializationContext context, String attributeName)
        throws SerializationException {
        Element element = context.element();
        String elementNamespaceUri = element.getNamespaceURI();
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
                    element.getQualifiedName() + "'. Unable to determine which one to choose: " + attributeNodes.stream()
                        .map(XsdAttributeDeclaration::getName)
                        .map(XmlExpandedName::toString)
                        .collect(Collectors.joining(",")));
        }
        if (attributeNodes.isEmpty()) {
            throw new SerializationException(
                "Invalid '" + attributeName + "' attribute found in " + element.getQualifiedName());
        }
        return attributeNodes.getFirst();
    }

    private void handleText(SerializationContext context) {
        Element element = context.element();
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
        Map<Element, Integer> positions = new IdentityHashMap<>();
        sorted.forEach(child -> positions.put(child.element(), positions.size()));
        context.element().sortContent(Filters.element(), Comparator.comparing(positions::get));
    }

    /**
     * Searches the namespace map and the namespaces in scope of the parent element for a namespace with the given
     * uri. The elements are added to their parents while the document is built, so the scope is complete.
     *
     * @param context current context
     * @param uri     uri of the namespace
     * @return namespace or null
     */
    private Namespace getNamespaceForUri(String uri, SerializationContext context) {
        if (uri == null || uri.isEmpty()) {
            return Namespace.NO_NAMESPACE;
        }
        // check preset
        Namespace namespace = options.namespaces.values().stream()
            .filter(candidate -> candidate.getURI().equals(uri))
            .findFirst()
            .orElse(null);
        if (namespace != null) {
            return namespace;
        }
        // check parent elements with same uri
        Element parentElement = context.getParentElement();
        if (parentElement != null) {
            namespace = XmlNamespaces.getNamespacesInScope(parentElement).values().stream()
                .filter(ns -> uri.equals(ns.getURI()))
                .findFirst()
                .orElse(null);
            if (namespace != null) {
                return namespace;
            }
        }
        return Namespace.getNamespace(uri);
    }

    private static Map.Entry<String, JsonNode> getRootEntry(ObjectNode json) throws SerializationException {
        Set<Map.Entry<String, JsonNode>> entries = json.properties();
        if (entries.isEmpty()) {
            throw new SerializationException(json + " doesn't have a root node");
        }
        Map.Entry<String, JsonNode> root = entries.iterator().next();
        if (!root.getValue().isObject()) {
            throw new SerializationException("root '" + root.getKey() + "' should be an object {} but is "
                + root.getValue());
        }
        return root;
    }

    private XmlName getName(SerializationContext context) throws SerializationException {
        Objects.requireNonNull(context);
        Namespace namespace = getNamespace(context);
        XmlQualifiedName serializedName = context.serializationNode.getName();
        return new XmlName(serializedName.localName(), namespace != null ? namespace : Namespace.NO_NAMESPACE);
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
        Namespace namespace = getNamespaceForPrefix(prefix, serializationNode, parentContext);
        if (namespace == null) {
            namespace = getNamespaceFromXsd(prefix);
        }
        if (namespace != null) {
            Namespace finalNamespace = namespace;
            return candidates.stream()
                .filter(xsdNode -> xsdNode.getUri().equals(finalNamespace.getURI()))
                .findFirst()
                .orElse(null);
        }
        return null;
    }

    private Namespace getNamespace(SerializationContext context) throws SerializationException {
        // XS:ANY
        if (context.isChildOfXsAny()) {
            return getNamespaceForXsAny(context);
        }
        // URI
        String uri = Namespace.NO_NAMESPACE.getURI();
        if (context.xsdElement != null) {
            uri = context.xsdElement.getUri();
        }
        // PREFIX
        XmlQualifiedName serializedName = context.serializationNode.getName();
        boolean prefixesRetained = settings().elementPrefixHandling().equals(PrefixHandling.RETAIN_ORIGINAL);
        if (prefixesRetained) {
            String prefix = serializedName.prefix();
            return Namespace.getNamespace(prefix, uri);
        }
        return getNamespaceForUri(uri, context);
    }

    private Namespace getNamespaceForXsAny(SerializationContext context) throws SerializationException {
        NamespaceDeclaration namespaceDeclaration = settings().namespaceDeclaration();
        // HANDLE OMITTED NAMESPACES
        if (NamespaceDeclaration.OMIT.equals(namespaceDeclaration)) {
            XsAnyNamespaceStrategy xsAnyNamespaceStrategy = settings().xsAnyNamespaceStrategy();
            if (XsAnyNamespaceStrategy.USE_EMPTY.equals(xsAnyNamespaceStrategy)) {
                return Namespace.NO_NAMESPACE;
            } else {
                Element parentElement = context.getParentElement();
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
        Namespace namespace = context.jsonNode().getNamespaces().get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // the topmost element of xs:any content without namespace declaration has no namespace, xml2json declares
        // inherited namespaces explicitly
        boolean xsAnyContentRoot = context.parentContext() == null || context.parentContext().xsdElement() != null;
        if (prefix.isEmpty() && xsAnyContentRoot) {
            return Namespace.NO_NAMESPACE;
        }
        Element parentElement = context.getParentElement();
        if (parentElement != null) {
            namespace = XmlNamespaces.getNamespacesInScope(parentElement).get(prefix);
            if (namespace != null) {
                return namespace;
            }
        }
        namespace = options.namespaces.get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // empty, xml or xmlns prefix, null if the prefix is not declared
        return XmlNamespaces.getDefaultNamespace(prefix);
    }

    private Namespace getNamespaceForPrefix(String prefix, SerializationNode serializationNode,
        SerializationContext parentContext) {
        // namespace is set
        Namespace namespace = options.namespaces.get(prefix);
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
        Element parentElement = parentContext != null ? parentContext.element : null;
        if (parentElement != null) {
            return XmlNamespaces.resolve(parentElement, prefix);
        }
        return null;
    }

    private Namespace getNamespaceFromXsd(String prefix) {
        Set<Namespace> xmlNamespaces = xsd().collectNamespaces(prefix);
        if (xmlNamespaces != null && xmlNamespaces.size() == 1) {
            return xmlNamespaces.iterator().next();
        }
        return null;
    }

    private Namespace getNamespace(String jsonKey, JsonNode jsonNode) {
        String prefix
            = style().xmlnsPrefix().equals(jsonKey) ? "" : jsonKey.substring(style().xmlnsPrefix().length() + 1);
        String uri = jsonNode.asText();
        return Namespace.getNamespace(prefix, uri);
    }

    /**
     * Returns the namespace of a prefixed attribute.
     *
     * @param context   the context of the element of the attribute
     * @param prefix    the prefix of the attribute
     * @param localName the local name of the attribute
     * @return the namespace, or null if the prefix can't be resolved
     */
    private Namespace getNamespace(SerializationContext context, String prefix, String localName) {
        // check namespace of element
        Namespace namespace = XmlNamespaces.resolve(context.element(), prefix);
        if (namespace != null) {
            return namespace;
        }
        // check predefined namespaces
        namespace = options.namespaces.get(prefix);
        if (namespace != null) {
            return namespace;
        }
        // check xsd: the schema documents bind the prefix to the namespace of an attribute declaration with this
        // local name (they may bind it to other namespaces as well)
        Set<Namespace> schemaNamespaces = xsd().collectNamespaces(prefix);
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
            .filter(uri -> schemaNamespaces.stream().anyMatch(schemaNamespace -> schemaNamespace.getURI().equals(uri)))
            .distinct()
            .toList();
        if (uris.size() == 1) {
            return Namespace.getNamespace(prefix, uris.getFirst());
        }
        // not declared (e.g. xs:anyAttribute): the prefix as the schema documents declare it, if it is unique
        return getNamespaceFromXsd(prefix);
    }

    private static final class SerializationContext {

        private final SerializationContext parentContext;
        private final XsdElementDeclaration xsdElement;
        private final SerializationNode serializationNode;
        private final List<SerializationContext> children;
        private Element element;

        private SerializationContext(SerializationContext parentContext, XsdElementDeclaration xsdElement,
            SerializationNode serializationNode) {
            this.parentContext = parentContext;
            this.xsdElement = xsdElement;
            this.serializationNode = serializationNode;
            this.children = new ArrayList<>();
        }

        public void setElement(Element element) {
            this.element = element;
        }

        public Element getParentElement() {
            return parentContext != null ? parentContext.element() : null;
        }

        @Override
        public String toString() {
            return serializationNode.name.toString();
        }

        public SerializationContext parentContext() {
            return parentContext;
        }

        public Element element() {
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
        private final Map<String, Namespace> namespaces;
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

        public Map<String, Namespace> getNamespaces() {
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
