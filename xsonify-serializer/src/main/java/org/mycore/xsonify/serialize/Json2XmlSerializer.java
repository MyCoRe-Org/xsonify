package org.mycore.xsonify.serialize;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jdom2.Attribute;
import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.Verifier;
import org.jdom2.filter.Filters;
import org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy;
import org.mycore.xsonify.serialize.SerializerSettings.EmptyValueHandling;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy;
import org.mycore.xsonify.serialize.internal.model.JsonAttribute;
import org.mycore.xsonify.serialize.internal.model.JsonChild;
import org.mycore.xsonify.serialize.internal.model.JsonPrimitive;
import org.mycore.xsonify.serialize.internal.model.JsonRoot;
import org.mycore.xsonify.serialize.internal.model.JsonType;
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
import org.mycore.xsonify.xsd.XsdChildOrder;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Converts JSON objects to JDOM documents using an XML schema.
 * When {@link SerializerSettings#omitRootElement()} is enabled, supply the root through {@link Options}.
 * Instances can be shared across threads.
 */
public final class Json2XmlSerializer extends SerializerBase {

    private static final String XSI_PREFIX = "xsi";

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
     * Creates a serializer with the schema, settings and style of another serializer and the given XML output
     * options. It shares their description with the other serializer, so it reads the JSON the other one writes.
     *
     * @param serializer the other serializer, e.g. an {@link Xml2JsonSerializer}
     * @param options    the XML output options
     */
    public Json2XmlSerializer(SerializerBase serializer, Options options) {
        super(serializer);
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
        return serialize(jsonObject, false).element().getDocument();
    }

    /**
     * Serializes a JSON object into an XML document like {@link #serialize(ObjectNode)}, and keeps where in the JSON
     * the nodes of the document come from. A client which edits the JSON, e.g. a form, can then show an error of the
     * document at the field it belongs to: validate the document with {@link org.mycore.xsonify.xsd.XsdValidator}
     * and look up each error with {@link Json2XmlResult#pointerOf(org.mycore.xsonify.xsd.XsdValidationError)}.
     *
     * @param jsonObject the JSON object to be serialized into XML.
     * @return the document with the JSON Pointers of its nodes
     * @throws SerializationException like {@link #serialize(ObjectNode)};
     *                                {@link SerializationException#getJsonPointer()} tells where the error is in the
     *                                JSON, if it is at a value
     */
    public Json2XmlResult serializeWithSources(ObjectNode jsonObject) throws SerializationException {
        SerializationContext root = serialize(jsonObject, true);
        IdentityHashMap<Element, String> elements = new IdentityHashMap<>();
        IdentityHashMap<Element, String> texts = new IdentityHashMap<>();
        IdentityHashMap<Attribute, String> attributes = new IdentityHashMap<>();
        Deque<SerializationContext> contexts = new ArrayDeque<>(List.of(root));
        while (!contexts.isEmpty()) {
            SerializationContext context = contexts.pop();
            String pointer = pointer(context);
            elements.put(context.element(), pointer);
            texts.put(context.element(), textPointer(context, pointer));
            if (context.attributeKeys != null) {
                context.attributeKeys.forEach((attribute, name) -> attributes.put(attribute,
                    child(pointer, style().attributePrefix() + name)));
            }
            JsonNode mixedContent = context.jsonNode().getMixedContent();
            if (mixedContent != null && mixedContent.isValueNode()) {
                // the elements of the string have no value of their own
                String stringPointer = child(pointer, style().mixedContentKey());
                context.element().getDescendants(Filters.element())
                    .forEach(element -> elements.putIfAbsent(element, stringPointer));
            }
            contexts.addAll(context.children());
        }
        return new Json2XmlResult(root.element().getDocument(), elements, texts, attributes);
    }

    /**
     * @return the JSON Pointer of the text of the element of the context: the text key, the mixed content (its only
     * text if it is an array with one), or the value of the element
     */
    private String textPointer(SerializationContext context, String pointer) {
        SerializationNode node = context.jsonNode();
        if (node.textInKey) {
            return child(pointer, style().textKey());
        }
        JsonNode mixedContent = node.getMixedContent();
        if (mixedContent == null) {
            return pointer;
        }
        String mixedPointer = child(pointer, style().mixedContentKey());
        if (mixedContent.isArray()) {
            List<Integer> texts = new ArrayList<>();
            for (int i = 0; i < mixedContent.size(); i++) {
                if (mixedContent.get(i).isValueNode() && !mixedContent.get(i).isNull()) {
                    texts.add(i);
                }
            }
            if (texts.size() == 1) {
                return child(mixedPointer, String.valueOf(texts.getFirst()));
            }
        }
        return mixedPointer;
    }

    /**
     * @param sources whether the contexts keep the JDOM attributes of the JSON attributes
     * @return the context of the root element
     */
    private SerializationContext serialize(ObjectNode jsonObject, boolean sources) throws SerializationException {
        try {
            SerializationContext root = createXmlDocument(jsonObject, sources);
            optimizeNamespaceDeclaration(root.element().getDocument());
            return root;
        } catch (IllegalArgumentException invalidXml) {
            // JDOM: IllegalAddException, IllegalNameException, IllegalDataException
            throw new SerializationException("Unable to create xml: " + invalidXml.getMessage(), invalidXml);
        }
    }

    private SerializationContext createXmlDocument(ObjectNode json, boolean sources) throws SerializationException {
        Map.Entry<String, JsonNode> wrapper = settings().omitRootElement() ? null : getRootEntry(json);
        ObjectNode jsonValue = wrapper == null ? json : (ObjectNode) wrapper.getValue();
        XmlName xmlName = options.rootName;
        SerializationNode jsonNode;
        XsdElementDeclaration xsdElement;
        SerializationContext context;
        List<String> path = wrapper != null ? List.of(wrapper.getKey()) : List.of();
        Supplier<String> pointer = () -> pointer(null, path);
        if (xmlName != null) {
            jsonNode = toJsonNode(xmlName.qualifiedName().toString(), jsonValue, pointer);
            jsonNode.path = path;
            JsonRoot root = model().getRoot(xmlName.expandedName());
            if (root == null) {
                throw new SerializationException("Unable to find root node '" + xmlName + "' in xsd definition");
            }
            xsdElement = root.declaration();
            context = context(null, xsdElement, xsdElement.isNillable(), jsonNode);
        } else {
            String jsonKey = options.rootLocalName;
            if (jsonKey == null) {
                if (wrapper == null) {
                    throw new SerializationException("Cannot determine the XML root name. Configure a root name or "
                        + "provide JSON with a root wrapper and set omitRootElement to false.");
                }
                jsonKey = wrapper.getKey();
            }
            jsonNode = toJsonNode(jsonKey, jsonValue, pointer);
            jsonNode.path = path;
            String localName = XmlQualifiedName.of(jsonKey).localName();
            List<XsdElementDeclaration> candidates = model().getRoots().stream()
                .map(JsonRoot::declaration)
                .filter(declaration -> declaration.getLocalName().equals(localName))
                .toList();
            if (candidates.isEmpty()) {
                throw new SerializationException("Unable to find root node '" + localName + "' in xsd definition");
            }
            xsdElement = candidates.size() == 1 ? candidates.getFirst()
                : selectByPrefix(jsonNode, null, candidates, XsdElementDeclaration::getUri);
            if (xsdElement == null) {
                throw new SerializationException("Root node '" + jsonKey + "' is declared in more than one "
                    + "namespace. Configure an explicit root name with its namespace.");
            }
            context = context(null, xsdElement, xsdElement.isNillable(), jsonNode);
            xmlName = getName(context);
        }
        context.sources = sources;
        createXmlDocument(xmlName, context);
        return context;
    }

    private void createXmlDocument(XmlName rootName, SerializationContext context) throws SerializationException {
        Element rootElement = new Element(rootName.local(), rootName.namespace());
        new Document(rootElement);
        context.setElement(rootElement);
        try {
            handleObject(context);
        } catch (SerializationException exception) {
            throw exception.atJsonPointer(pointer(context));
        } catch (IllegalArgumentException invalidXml) {
            throw invalidXml(invalidXml, pointer(context));
        }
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

    /**
     * @param path the keys and indexes of the value in the value of the parent, see {@link SerializationNode#path}
     */
    private void serializeElement(String jsonKey, JsonNode jsonValue, SerializationContext parentContext,
        List<String> path) throws SerializationException {
        serializeElement(jsonKey, jsonValue, parentContext, false, path);
    }

    /**
     * @param arrayItem whether the value is an item of the array of repeated elements
     * @param path      the keys and indexes of the value in the value of the parent
     */
    private void serializeElement(String jsonKey, JsonNode jsonValue, SerializationContext parentContext,
        boolean arrayItem, List<String> path) throws SerializationException {
        try {
            SerializationNode serializationNode;
            if (jsonValue.isArray() && isListValue(jsonKey, (ArrayNode) jsonValue, arrayItem, parentContext)) {
                serializationNode = new SerializationNode(jsonKey);
                serializationNode.text = toText(jsonValue);
            } else if (jsonValue.isArray()) {
                serializeArray(jsonKey, (ArrayNode) jsonValue, parentContext, path);
                return;
            } else if (jsonValue.isObject()) {
                serializationNode = toJsonNode(jsonKey, (ObjectNode) jsonValue, () -> pointer(parentContext, path));
            } else if (jsonValue.isNull()) {
                // an element without value: xsi:nil
                serializationNode = new SerializationNode(jsonKey);
                serializationNode.nil = true;
            } else if (jsonValue.isValueNode()) {
                serializationNode = new SerializationNode(jsonKey);
                serializationNode.text = jsonValue.asText();
            } else {
                throw new SerializationException("Unable to serialize '" + jsonKey + "'.");
            }
            serializationNode.path = path;
            serializeNode(jsonKey, serializationNode, parentContext);
        } catch (SerializationException exception) {
            // the innermost pointer is kept
            throw exception.atJsonPointer(pointer(parentContext, path));
        } catch (IllegalArgumentException invalidXml) {
            throw invalidXml(invalidXml, pointer(parentContext, path));
        }
    }

    private void serializeNode(String jsonKey, SerializationNode serializationNode, SerializationContext parentContext)
        throws SerializationException {
        JsonChild child = getChild(jsonKey, serializationNode, parentContext);
        // null of an element which can't be nil: cleared, an empty element even if its type has empty content
        boolean cleared = omitEmptyValues() && serializationNode.nil && child != null && !child.nillable();
        if (cleared) {
            serializationNode.nil = false;
        }
        SerializationContext context = child != null
            ? context(parentContext, child.declaration(), child.nillable(), serializationNode)
            : context(parentContext, null, true, serializationNode);
        XmlName name = getName(context);
        context.setElement(new Element(name.local(), name.namespace()));
        parentContext.children().add(context);
        handleObject(context);
        if (omitEmptyValues()) {
            // the parent omits it, once all its children are known
            context.empty = cleared || isEmpty(context);
        }
    }

    private boolean omitEmptyValues() {
        return settings().emptyValueHandling() == EmptyValueHandling.OMIT_OPTIONAL;
    }

    /**
     * Checks if an element is empty, see {@link EmptyValueHandling#OMIT_OPTIONAL}: an element of a type with empty
     * content, nil and content of xs:any are not. Its children are checked already: an empty child which is kept,
     * e.g. because it is required, doesn't make the element non-empty. Mixed content written as a string has child
     * elements without a context, which are content. Text which consists only of whitespace is empty in mixed content,
     * e.g. the line break a cleared text editor leaves behind, and if its type collapses whitespace, e.g. a
     * {@code xs:token} or a number; the whitespace of a value like a {@code xs:string} is content.
     */
    private boolean isEmpty(SerializationContext context) {
        JsonType type = context.type();
        if (context.jsonNode().nil || type == null || type.getContent() == JsonType.Content.EMPTY) {
            return false;
        }
        Set<Element> emptyChildren = Collections.newSetFromMap(new IdentityHashMap<>());
        for (SerializationContext child : context.children()) {
            if (!child.empty) {
                return false;
            }
            emptyChildren.add(child.element());
        }
        Element element = context.element();
        boolean noContent = element.getContent().stream()
            .allMatch(content -> content instanceof Element child ? emptyChildren.contains(child)
                : content instanceof Text text && isEmptyText(type, text.getText()));
        return noContent && element.getAttributes().stream()
            .allMatch(attribute -> isEmptyAttribute(context, attribute));
    }

    private static boolean isEmptyText(JsonType type, String text) {
        if (type.isMixed()) {
            return Verifier.isAllXMLWhitespace(text);
        }
        XsdSimpleTypeDefinition textType = type.getTextType();
        return textType != null ? textType.normalize(text).isEmpty() : text.isEmpty();
    }

    /**
     * Checks if the value of an attribute is empty, after its whitespace is normalized by its type. The xsi attributes
     * aren't declared, they all collapse whitespace.
     *
     * @param declaration the declaration of the attribute, or null if it has none
     */
    private static boolean hasEmptyValue(Attribute attribute, XsdAttributeDeclaration declaration) {
        String value = attribute.getValue();
        if (XmlNamespaces.XML_SCHEMA_INSTANCE_URI.equals(attribute.getNamespaceURI())) {
            return Verifier.isAllXMLWhitespace(value);
        }
        XsdSimpleTypeDefinition type = declaration != null ? declaration.getType() : null;
        return type != null ? type.normalize(value).isEmpty() : value.isEmpty();
    }

    /**
     * An attribute without content: its value is empty, it is {@code xsi:nil="false"}, which a form writes for an
     * unchecked box, or it is the fixed value of a required attribute or of one json2xml restored
     * ({@link FixedAttributeHandling#OMIT_IN_JSON}). An optional fixed attribute is a flag set in the JSON.
     */
    private boolean isEmptyAttribute(SerializationContext context, Attribute attribute) {
        XmlExpandedName name = new XmlExpandedName(attribute.getName(), attribute.getNamespaceURI());
        XsdAttributeDeclaration declaration = context.xsdElement().getAttribute(name);
        if (hasEmptyValue(attribute, declaration) || isNotNil(attribute)) {
            return true;
        }
        if (declaration == null || !attribute.getValue().equals(declaration.getFixedValue())) {
            return false;
        }
        if (declaration.isRequired()) {
            return true;
        }
        JsonAttribute jsonAttribute = context.type().getAttribute(name);
        return settings().fixedAttributeHandling() == FixedAttributeHandling.OMIT_IN_JSON
            && jsonAttribute != null && jsonAttribute.omitted();
    }

    private static boolean isNotNil(Attribute attribute) {
        return XmlNamespaces.XML_SCHEMA_INSTANCE_URI.equals(attribute.getNamespaceURI())
            && "nil".equals(attribute.getName())
            && List.of("false", "0").contains(attribute.getValue().strip());
    }

    /**
     * Omits the empty children which can be left out, see {@link EmptyValueHandling#OMIT_OPTIONAL}. The empty children
     * are left out, but the last one of a required name. If the remaining children can't be valid then, the fewest
     * empty children which make them valid are kept, e.g. the selected element of each required choice, see
     * {@link XsdChildOrder#selectValid}. They are selected of all empty children: with the order key, the required
     * child may only fit at an earlier place.
     * <p>
     * Children are omitted after the order key is applied, which counts the empty ones. The children aren't sorted
     * again then, so they must be valid in their order. Otherwise, they are sorted afterwards: the empty children are
     * selected in the order they will be sorted into.
     * </p>
     * <p>
     * If the validity can't be determined, the empty children are kept: without a child order (the content model is
     * too large), or if the selection gives up and all children together are valid.
     * </p>
     *
     * @param ordered whether the order key ordered the children
     */
    private static void omitEmptyChildren(SerializationContext context, boolean ordered) {
        XsdElementDeclaration declaration = context.xsdElement();
        if (declaration == null) {
            return;
        }
        List<SerializationContext> children = context.children();
        Set<SerializationContext> keep = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<XmlExpandedName> keptNames = new HashSet<>();
        children.stream().filter(child -> !child.empty).forEach(child -> {
            keep.add(child);
            keptNames.add(nameOf(child));
        });
        for (SerializationContext child : children.reversed()) {
            if (child.empty && declaration.isRequired(nameOf(child)) && keptNames.add(nameOf(child))) {
                keep.add(child);
            }
        }
        if (keep.size() == children.size()) {
            return;
        }
        XsdChildOrder childOrder = declaration.getChildOrder();
        if (childOrder == null) {
            // an empty child could be needed, e.g. the selected element of a required choice
            return;
        }
        if (!canBeValid(children, keep::contains, childOrder, ordered)) {
            Set<SerializationContext> selected = selectFewest(children, child -> child.empty, childOrder, ordered);
            if (selected == null) {
                // fewer to select from
                selected = selectFewest(children, child -> !keep.contains(child), childOrder, ordered);
            }
            if (selected != null) {
                keep.clear();
                keep.addAll(selected);
            } else if (canBeValid(children, child -> true, childOrder, ordered)) {
                // the selection gave up
                return;
            }
        }
        for (SerializationContext child : List.copyOf(children)) {
            if (!keep.contains(child)) {
                context.element().removeContent(child.element());
                children.remove(child);
            }
        }
    }

    private static boolean canBeValid(List<SerializationContext> children, Predicate<SerializationContext> kept,
        XsdChildOrder childOrder, boolean ordered) {
        List<XmlExpandedName> names = names(children.stream().filter(kept).toList());
        return ordered ? childOrder.isValid(names) : childOrder.canBeValid(names);
    }

    /**
     * Selects the children to keep: the others, and the fewest optional ones which make them valid. Unless the
     * children are ordered, they are tried in the order they would be sorted into, and then by their position in the
     * content model, which finds a selection if all of them together have no valid order, e.g. both elements of a
     * required choice.
     *
     * @return the children to keep, null if no selection is valid or the selection gives up
     */
    private static Set<SerializationContext> selectFewest(List<SerializationContext> children,
        Predicate<SerializationContext> optional, XsdChildOrder childOrder, boolean ordered) {
        List<List<SerializationContext>> sequences = new ArrayList<>();
        if (ordered) {
            sequences.add(children);
        } else {
            sequences.add(childOrder.toValidOrder(children, Json2XmlSerializer::nameOf));
            sequences.add(children.stream()
                .sorted(Comparator.comparingInt(child -> childOrder.getPosition(nameOf(child))))
                .toList());
        }
        for (List<SerializationContext> sequence : sequences) {
            BitSet optionalIndices = new BitSet();
            for (int index = 0; index < sequence.size(); index++) {
                if (optional.test(sequence.get(index))) {
                    optionalIndices.set(index);
                }
            }
            BitSet selected = childOrder.selectValid(names(sequence), optionalIndices);
            if (selected != null) {
                Set<SerializationContext> keep = Collections.newSetFromMap(new IdentityHashMap<>());
                selected.stream().forEach(index -> keep.add(sequence.get(index)));
                return keep;
            }
        }
        return null;
    }

    private static XmlExpandedName nameOf(SerializationContext context) {
        return new XmlExpandedName(context.element().getName(), context.element().getNamespaceURI());
    }

    private static List<XmlExpandedName> names(List<SerializationContext> contexts) {
        return contexts.stream().map(Json2XmlSerializer::nameOf).toList();
    }

    /**
     * Removes the attributes with an empty value which are optional, see {@link EmptyValueHandling#OMIT_OPTIONAL}.
     * The xsi attributes aren't declared, and none of them allows an empty value, e.g. a cleared {@code xsi:nil}.
     */
    private static void omitEmptyAttributes(SerializationContext context) {
        boolean declared = context.xsdElement() != null && context.type() != null;
        context.element().getAttributes().removeIf(attribute -> {
            XsdAttributeDeclaration declaration = declared ? context.xsdElement()
                .getAttribute(new XmlExpandedName(attribute.getName(), attribute.getNamespaceURI())) : null;
            if (!hasEmptyValue(attribute, declaration)) {
                return false;
            }
            if (XmlNamespaces.XML_SCHEMA_INSTANCE_URI.equals(attribute.getNamespaceURI())) {
                return true;
            }
            return declaration != null && !declaration.isRequired();
        });
    }

    /**
     * An array is the value of one element of a list type if its items are values. Repeated elements are an array
     * of arrays, objects or nulls then.
     * <p>
     * An empty array is ambiguous: no element, or one element with an empty list. xml2json writes an empty list
     * as {@code []}, but in an array, {@code [[]]}, if the child is always an array. So an empty array is no element
     * if it isn't an item and the child is always an array, or if the parent type has no child of this name.
     * </p>
     */
    private boolean isListValue(String jsonKey, ArrayNode jsonArray, boolean arrayItem,
        SerializationContext parentContext) throws SerializationException {
        // a null item: an empty item of a list, unless all are null (repeated elements which are nil)
        boolean value = false;
        for (JsonNode item : jsonArray) {
            if (!item.isValueNode()) {
                return false;
            }
            value |= !item.isNull();
        }
        if (!value && !jsonArray.isEmpty()) {
            return false;
        }
        if (jsonArray.isEmpty() && !arrayItem && !hasChild(jsonKey, parentContext)) {
            return false;
        }
        JsonChild child = getChild(jsonKey, new SerializationNode(jsonKey), parentContext);
        if (child == null || !JsonPrimitive.isList(model().getType(child.declaration()).getTextType())) {
            return false;
        }
        return !jsonArray.isEmpty() || arrayItem || child.cardinality() != JsonChild.Cardinality.ARRAY;
    }

    /**
     * @return whether the parent type has a child with the local name of the key
     */
    private static boolean hasChild(String jsonKey, SerializationContext parentContext) {
        JsonType parentType = parentContext.type();
        return parentType != null
            && !parentType.getChildrenByLocalName(XmlQualifiedName.of(jsonKey).localName()).isEmpty();
    }

    /**
     * @return the text of a json value; the items of a list (an array) are separated by a space. null is no text,
     * e.g. of a cleared attribute, and no item of a list.
     */
    private String toText(JsonNode jsonValue) {
        if (jsonValue.isNull()) {
            return "";
        }
        if (!jsonValue.isArray()) {
            return jsonValue.asText();
        }
        List<String> items = new ArrayList<>();
        jsonValue.forEach(item -> {
            if (!item.isNull()) {
                items.add(item.asText());
            }
        });
        if (omitEmptyValues()) {
            // a list has no empty items: whitespace separates them
            items.removeIf(String::isEmpty);
        }
        return String.join(" ", items);
    }

    /**
     * @param path the keys and indexes of the array in the value of the parent
     */
    private void serializeArray(String jsonKey, ArrayNode jsonArray, SerializationContext parentContext,
        List<String> path) throws SerializationException {
        for (int i = 0; i < jsonArray.size(); i++) {
            serializeElement(jsonKey, jsonArray.get(i), parentContext, true, append(path, String.valueOf(i)));
        }
    }

    private static List<String> append(List<String> path, String key) {
        List<String> appended = new ArrayList<>(path.size() + 1);
        appended.addAll(path);
        appended.add(key);
        return List.copyOf(appended);
    }

    private void serializeMixedContent(JsonNode mixedContent, SerializationContext parentContext)
        throws SerializationException {
        Element parentElement = parentContext.element();
        if (mixedContent.isNull()) {
            // no content
            return;
        }
        if (mixedContent.isValueNode()) {
            String contentAsString = mixedContent.asText();
            try {
                List<Content> contentList
                    = XmlContents.decodeContent(contentAsString, parentElement.getNamespacesInScope());
                parentElement.addContent(contentList);
            } catch (XmlException exc) {
                throw new SerializationException("Unable to serialize mixed content: " + contentAsString, exc)
                    .atJsonPointer(child(pointer(parentContext), style().mixedContentKey()));
            }
        } else if (mixedContent.isArray()) {
            serializeMixedContent((ArrayNode) mixedContent, parentContext);
        } else {
            throw new SerializationException("Unable to serialize mixed content: " + mixedContent)
                .atJsonPointer(child(pointer(parentContext), style().mixedContentKey()));
        }
    }

    private void serializeMixedContent(ArrayNode mixedContentArray, SerializationContext parentContext)
        throws SerializationException {
        Element parentElement = parentContext.element();
        for (int i = 0; i < mixedContentArray.size(); i++) {
            JsonNode mixedContent = mixedContentArray.get(i);
            if (mixedContent.isNull()) {
                continue;
            }
            List<String> path = List.of(style().mixedContentKey(), String.valueOf(i));
            if (mixedContent.isValueNode()) {
                try {
                    parentElement.addContent(new Text(mixedContent.asText()));
                } catch (IllegalArgumentException invalidXml) {
                    // e.g. a control character
                    throw invalidXml(invalidXml, pointer(parentContext, path));
                }
            } else if (mixedContent.isObject()) {
                JsonNode name = mixedContent.get(style().mixedContentElementNameKey());
                if (name == null || !name.isTextual()) {
                    throw new SerializationException("The element of mixed content has no name ('"
                        + style().mixedContentElementNameKey() + "'): " + mixedContent)
                        .atJsonPointer(pointer(parentContext, path));
                }
                serializeElement(name.asText(), mixedContent, parentContext, path);
            }
        }
    }

    /**
     * @param pointer the JSON Pointer of the object, for errors
     */
    private SerializationNode toJsonNode(String jsonKey, ObjectNode jsonObject, Supplier<String> pointer)
        throws SerializationException {
        SerializationNode serializationNode = new SerializationNode(jsonKey);
        for (Map.Entry<String, JsonNode> entry : jsonObject.properties()) {
            if (entry.getKey().startsWith(style().xmlnsPrefix())) {
                Namespace namespace;
                try {
                    namespace = getNamespace(entry.getKey(), entry.getValue());
                } catch (IllegalArgumentException invalidXml) {
                    // e.g. an invalid prefix
                    throw invalidXml(invalidXml, child(pointer.get(), entry.getKey()));
                }
                serializationNode.namespaces.put(namespace.getPrefix(), namespace);
            } else if (entry.getKey().startsWith(style().attributePrefix())) {
                String attributeName = entry.getKey().substring(style().attributePrefix().length());
                serializationNode.attributes.put(attributeName, toText(entry.getValue()));
            } else if (entry.getKey().equals(style().textKey())) {
                serializationNode.text = toText(entry.getValue());
                serializationNode.textInKey = true;
            } else if (entry.getKey().equals(style().mixedContentKey())) {
                serializationNode.mixedContent = entry.getValue();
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
        if (omitEmptyValues()) {
            omitEmptyAttributes(context);
        }
        if (context.jsonNode().nil) {
            // xs:any content has no declaration, so it may be nil
            if (!context.isNillable()) {
                throw new SerializationException("'" + context.xsdElement().getLocalName() + "' is null, but the "
                    + "element is not nillable.");
            }
            context.element().setAttribute("nil", "true", getNamespace(context, XSI_PREFIX, "nil"));
            return;
        }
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
        JsonType type = context.type();
        if (FixedAttributeHandling.OMIT_IN_JSON.equals(settings().fixedAttributeHandling()) && type != null) {
            for (JsonAttribute attribute : type.getAttributes()) {
                if (!attribute.omitted()) {
                    continue;
                }
                // set directly: the local name alone may match another attribute
                XsdAttributeDeclaration declaration = attribute.declaration();
                context.element().setAttribute(declaration.getLocalName(), declaration.getFixedValue(),
                    getAttributeNamespace(declaration, context));
            }
        }
        // json attributes
        for (Map.Entry<String, String> entry : context.jsonNode().getAttributes().entrySet()) {
            String name = entry.getKey();
            try {
                Attribute attribute = handleAttribute(context, name, entry.getValue());
                if (context.sources) {
                    if (context.attributeKeys == null) {
                        context.attributeKeys = new IdentityHashMap<>();
                    }
                    context.attributeKeys.put(attribute, name);
                }
            } catch (SerializationException exception) {
                throw exception.atJsonPointer(child(pointer(context), style().attributePrefix() + name));
            } catch (IllegalArgumentException invalidXml) {
                throw invalidXml(invalidXml, child(pointer(context), style().attributePrefix() + name));
            }
        }
    }

    /**
     * @return the attribute
     */
    private Attribute handleAttribute(SerializationContext context, String attributeName, String attributeValue)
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
            return element.getAttribute(localName, namespace);
        }
        // handle xs:any attributes
        if (context.type() == null) {
            element.setAttribute(attributeName, attributeValue, Namespace.NO_NAMESPACE);
            return element.getAttribute(attributeName, Namespace.NO_NAMESPACE);
        }
        XsdAttributeDeclaration attributeNode = getAttributeNode(context, attributeName);
        Namespace namespace = getAttributeNamespace(attributeNode, context);
        element.setAttribute(attributeName, attributeValue, namespace);
        return element.getAttribute(attributeName, namespace);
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
        List<XsdAttributeDeclaration> attributeNodes = context.type().getAttributesByLocalName(attributeName).stream()
            .map(JsonAttribute::declaration)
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

    private void handleText(SerializationContext context) throws SerializationException {
        Element element = context.element();
        SerializationNode serializationNode = context.jsonNode();
        // an empty text ("" in json, e.g. for <a/> with PlainTextHandling.SIMPLIFY_IF_POSSIBLE) adds no text node
        if (serializationNode.getText() != null && !serializationNode.getText().isEmpty()) {
            try {
                element.setText(serializationNode.getText());
            } catch (IllegalArgumentException invalidXml) {
                // e.g. a control character
                String pointer = pointer(context);
                throw invalidXml(invalidXml, serializationNode.textInKey ? child(pointer, style().textKey()) : pointer);
            }
        }
    }

    private void handleChildren(SerializationContext context) throws SerializationException {
        for (Map.Entry<String, JsonNode> child : context.jsonNode().getChildren().entrySet()) {
            serializeElement(child.getKey(), child.getValue(), context, List.of(child.getKey()));
        }
        List<String> order = context.jsonNode().getOrder();
        if (order != null) {
            sortChildren(context, sortByOrder(context.children(), order));
        }
        if (omitEmptyValues()) {
            omitEmptyChildren(context, order != null);
        }
        if (order == null && context.xsdElement() != null && context.xsdElement().getChildOrder() != null
            && context.children().size() > 1) {
            List<SerializationContext> sorted = sortBySchema(context.children(),
                context.xsdElement().getChildOrder());
            if (sorted != context.children()) {
                sortChildren(context, sorted);
            }
        }
    }

    /**
     * Without an order key, the children are grouped by name in JSON order. A client can add a key at any place,
     * e.g. a form appends it, so the JSON order can be invalid in a sequence: then the children are brought into an
     * order the content model allows, see {@link XsdChildOrder#toValidOrder}. A valid order is kept, e.g. of an
     * unbounded choice. This also sorts a stored document whose children are in an invalid order, if xml2json didn't
     * write the order key for it.
     *
     * @return the sorted children, or the given list if their order is kept
     */
    private static List<SerializationContext> sortBySchema(List<SerializationContext> children,
        XsdChildOrder childOrder) {
        return childOrder.toValidOrder(children, Json2XmlSerializer::nameOf);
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

    /**
     * @return the child of the parent type with the local name of the key, null for content of xs:any
     * @throws SerializationException if the parent type has no such child, or if it is ambiguous
     */
    private JsonChild getChild(String jsonKey, SerializationNode serializationNode,
        SerializationContext parentContext)
        throws SerializationException {
        String localName = XmlQualifiedName.of(jsonKey).localName();
        JsonType parentType = parentContext.type();
        // xs:any check
        if (parentType == null) {
            return null;
        }
        // json2xml accepts the key with or without prefix, whatever xml2json writes
        List<JsonChild> candidates = parentType.getChildrenByLocalName(localName);
        if (candidates.isEmpty()) {
            // in case the parent element has a xs:any element
            if (parentType.hasAny()) {
                return null;
            }
            // not found -> can't recover from this
            throw new SerializationException("'" + localName + "' is not a valid child of '" +
                parentContext.xsdElement().getLocalName() + "'.");
        }
        JsonChild child = candidates.size() == 1 ? candidates.getFirst()
            : selectByPrefix(serializationNode, parentContext, candidates, candidate -> candidate.name().uri());
        // the same element declared more than once in the content model with different types: ambiguous
        if (child == null || child.declaration() == null) {
            throw new SerializationException("Multiple element definitions of '" + localName + "' found in " +
                parentContext.xsdElement().getLocalName() + ". Getting the element declaration is therefore " +
                "ambiguous.");
        }
        return child;
    }

    /**
     * Selects one of several elements with the same local name in different namespaces by the prefix of the json
     * key.
     *
     * @return the element in the namespace of the prefix, or null if the prefix can't be resolved
     */
    private <T> T selectByPrefix(SerializationNode serializationNode, SerializationContext parentContext,
        List<T> candidates, Function<T, String> uri) {
        String prefix = serializationNode.getName().prefix();
        Namespace namespace = getNamespaceForPrefix(prefix, serializationNode, parentContext);
        if (namespace == null) {
            namespace = getNamespaceFromXsd(prefix);
        }
        if (namespace == null) {
            return null;
        }
        String namespaceUri = namespace.getURI();
        return candidates.stream()
            .filter(candidate -> uri.apply(candidate).equals(namespaceUri))
            .findFirst()
            .orElse(null);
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
        boolean xsAnyContentRoot = context.parentContext() == null || context.parentContext().type() != null;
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
        Namespace namespace = resolveAttributeNamespace(context, prefix, localName);
        if (namespace == null && XSI_PREFIX.equals(prefix)) {
            // xml2json writes the attributes of XML Schema instance with the prefix of the document, usually xsi
            return Namespace.getNamespace(XSI_PREFIX, XmlNamespaces.XML_SCHEMA_INSTANCE_URI);
        }
        return namespace;
    }

    private Namespace resolveAttributeNamespace(SerializationContext context, String prefix, String localName) {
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
        if (context.type() == null) {
            // content of xs:any: the prefix as the schema documents declare it, if it is unique
            return getNamespaceFromXsd(prefix);
        }
        List<String> uris = context.type().getAttributesByLocalName(localName).stream()
            .map(JsonAttribute::declaration)
            .map(XsdAttributeDeclaration::getUri)
            .filter(uri -> !uri.isEmpty())
            .filter(uri -> schemaNamespaces.stream().anyMatch(schemaNamespace -> schemaNamespace.getURI().equals(uri)))
            .distinct()
            .toList();
        if (uris.size() == 1) {
            return Namespace.getNamespace(prefix, uris.getFirst());
        }
        // not declared (e.g. xs:anyAttribute): the prefix as the schema documents declare it, if it is unique
        return getNamespaceFromXsd(prefix);
    }

    /**
     * @param nillable whether the element can be nil: its declaration (or one of the declarations of its
     *                 {@link JsonChild}) is nillable, or it has none (content of xs:any)
     */
    private SerializationContext context(SerializationContext parentContext, XsdElementDeclaration declaration,
        boolean nillable, SerializationNode serializationNode) {
        JsonType type = declaration != null ? model().getType(declaration) : null;
        SerializationContext context = new SerializationContext(parentContext, declaration, type, nillable,
            serializationNode);
        context.sources = parentContext != null && parentContext.sources;
        return context;
    }

    // JSON POINTERS

    /**
     * @return the JSON Pointer of the value of the element of the context
     */
    private static String pointer(SerializationContext context) {
        Deque<SerializationContext> contexts = new ArrayDeque<>();
        for (SerializationContext current = context; current != null; current = current.parentContext()) {
            contexts.push(current);
        }
        StringBuilder pointer = new StringBuilder();
        contexts.forEach(current -> current.jsonNode().path.forEach(key -> pointer.append('/').append(escape(key))));
        return pointer.toString();
    }

    /**
     * @return the JSON Pointer of a value in the value of the element of the context
     */
    private static String pointer(SerializationContext parentContext, List<String> path) {
        String pointer = parentContext != null ? pointer(parentContext) : "";
        for (String key : path) {
            pointer = child(pointer, key);
        }
        return pointer;
    }

    private static String child(String pointer, String key) {
        return pointer + "/" + escape(key);
    }

    private static String escape(String key) {
        return key.replace("~", "~0").replace("/", "~1");
    }

    private static SerializationException invalidXml(IllegalArgumentException invalidXml, String pointer) {
        // JDOM: IllegalAddException, IllegalNameException, IllegalDataException
        return new SerializationException("Unable to create xml: " + invalidXml.getMessage(), invalidXml)
            .atJsonPointer(pointer);
    }

    private static final class SerializationContext {

        private final SerializationContext parentContext;
        private final XsdElementDeclaration xsdElement;
        private final JsonType type;
        private final boolean nillable;
        private final SerializationNode serializationNode;
        private final List<SerializationContext> children;
        private Element element;
        // set if empty values are omitted, see EmptyValueHandling#OMIT_OPTIONAL
        private boolean empty;
        // whether the JDOM attributes of the JSON attributes are kept, see serializeWithSources
        private boolean sources;
        // the JDOM attributes of the JSON attributes, by their name in JSON (without the attribute prefix), if sources
        // are kept
        private Map<Attribute, String> attributeKeys;

        private SerializationContext(SerializationContext parentContext, XsdElementDeclaration xsdElement,
            JsonType type, boolean nillable, SerializationNode serializationNode) {
            this.parentContext = parentContext;
            this.xsdElement = xsdElement;
            this.type = type;
            this.nillable = nillable;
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

        /**
         * @return true if the element can be nil
         */
        public boolean isNillable() {
            return nillable;
        }

        /**
         * @return the type of the element, or null for content of xs:any
         */
        public JsonType type() {
            return type;
        }

        public SerializationNode jsonNode() {
            return serializationNode;
        }

        public List<SerializationContext> children() {
            return children;
        }

        public boolean isChildOfXsAny() {
            if (type != null) {
                return false;
            }
            SerializationContext parentContext = parentContext();
            while (parentContext != null) {
                if (parentContext.type != null) {
                    return parentContext.type.hasAny();
                }
                parentContext = parentContext.parentContext();
            }
            return false;
        }

    }

    private static class SerializationNode {

        private final String jsonKey;
        private final XmlQualifiedName name;
        // the keys and indexes of the value in the value of the parent element, e.g. ["titleInfo", "0"]; empty for
        // the root without wrapper
        private List<String> path = List.of();
        private String text;
        // whether the text is under the text key, not the value itself
        private boolean textInKey;
        private JsonNode mixedContent;
        private List<String> order;
        private boolean nil;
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

        public List<String> getOrder() {
            return order;
        }

        public String getJsonKey() {
            return jsonKey;
        }

    }

}
