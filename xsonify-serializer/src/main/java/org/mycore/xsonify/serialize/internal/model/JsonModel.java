package org.mycore.xsonify.serialize.internal.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import org.jdom2.Namespace;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.internal.model.JsonChild.Cardinality;
import org.mycore.xsonify.serialize.internal.model.JsonKey.PrefixRule;
import org.mycore.xsonify.serialize.internal.model.JsonType.Content;
import org.mycore.xsonify.serialize.internal.model.JsonType.TextForm;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;

/**
 * Describes the JSON xsonify writes for the documents of a schema with given settings: for each type definition the
 * keys of the JSON object, whether a value is single or an array, required or optional, and its JSON
 * type. Parts which depend on the document are described as rules, e.g. a key with the prefix the document uses
 * ({@link JsonKey.PrefixRule}), a value which is a plain value or an object ({@link TextForm#VALUE_OR_OBJECT}), or
 * whether the order key is written ({@link JsonType#hasOrder()}).
 * <p>
 * The model is built completely when it is created and is immutable afterward, so it can be shared between
 * threads.
 * </p>
 */
public final class JsonModel {

    private final Xsd xsd;

    private final SerializerSettings settings;

    private final List<JsonRoot> roots;

    private final Map<XmlExpandedName, JsonRoot> rootIndex;

    private final List<JsonType> types;

    private final Map<XsdElementDeclaration, JsonType> typeByDeclaration;

    /**
     * Builds the model.
     *
     * @param xsd      the schema
     * @param settings the settings of the serializers
     */
    public JsonModel(Xsd xsd, SerializerSettings settings) {
        this.xsd = Objects.requireNonNull(xsd);
        this.settings = Objects.requireNonNull(settings);
        Builder builder = new Builder();
        this.roots = List.copyOf(builder.roots);
        Map<XmlExpandedName, JsonRoot> rootMap = new LinkedHashMap<>();
        this.roots.forEach(root -> rootMap.put(root.declaration().getName(), root));
        this.rootIndex = Map.copyOf(rootMap);
        this.types = List.copyOf(builder.types.values());
        this.typeByDeclaration = Collections.unmodifiableMap(builder.typeByDeclaration);
    }

    /**
     * @return the schema
     */
    public Xsd getXsd() {
        return xsd;
    }

    /**
     * @return the settings
     */
    public SerializerSettings getSettings() {
        return settings;
    }

    /**
     * @return the elements which can be the root of a document, in the order of the schema
     */
    public List<JsonRoot> getRoots() {
        return roots;
    }

    /**
     * @param name the name of a global element
     * @return the root, or null if the schema declares no such global element or if it is abstract
     */
    public JsonRoot getRoot(XmlExpandedName name) {
        return rootIndex.get(name);
    }

    /**
     * @return all types, in the order their first declaration was found
     */
    public Collection<JsonType> getTypes() {
        return types;
    }

    /**
     * @param declaration an element declaration of the schema
     * @return the type of the declaration
     * @throws IllegalArgumentException if the declaration doesn't belong to the schema
     */
    public JsonType getType(XsdElementDeclaration declaration) {
        JsonType type = typeByDeclaration.get(declaration);
        if (type == null) {
            throw new IllegalArgumentException("Unknown element declaration: " + declaration);
        }
        return type;
    }

    /**
     * Returns how an element without declaration is written, e.g. content of {@code xs:any}: its type is unknown, so
     * it is never {@link TextForm#VALUE} only. A declared element has the text form of its type, see
     * {@link JsonType#getTextForm()}.
     *
     * @return {@link TextForm#VALUE_OR_OBJECT} for {@link PlainTextHandling#SIMPLIFY_IF_POSSIBLE}, otherwise
     * {@link TextForm#OBJECT}
     */
    public TextForm getUndeclaredTextForm() {
        return settings.plainTextHandling() == PlainTextHandling.SIMPLIFY_IF_POSSIBLE ? TextForm.VALUE_OR_OBJECT
            : TextForm.OBJECT;
    }

    /**
     * Builds the model in the constructor of {@link JsonModel}. Each type is built from one of its declarations and
     * references other types only by declaration, so recursive types need no special handling.
     */
    private final class Builder {

        private final List<JsonRoot> roots = new ArrayList<>();

        // the key is the name of a named type or the declaration which contains an anonymous type
        private final Map<Object, JsonType> types = new LinkedHashMap<>();

        private final Map<XsdElementDeclaration, JsonType> typeByDeclaration = new IdentityHashMap<>();


        Builder() {
            for (XsdElementDeclaration declaration : xsd.getElementDeclarations()) {
                JsonType type = types.get(typeKey(declaration));
                if (type == null) {
                    type = buildType(declaration);
                    types.put(typeKey(declaration), type);
                }
                typeByDeclaration.put(declaration, type);
            }
            for (XsdElementDeclaration declaration : xsd.getGlobalElementDeclarations()) {
                if (!declaration.isAbstract()) {
                    roots.add(new JsonRoot(declaration, elementKey(declaration.getName(), false)));
                }
            }
        }

        /**
         * The key of the type of a declaration: the name of a named type, the declaration for an anonymous type. A
         * named type is unique by its name, and Xerces creates one declaration per anonymous type.
         */
        private static Object typeKey(XsdElementDeclaration declaration) {
            return declaration.getTypeName() != null ? declaration.getTypeName() : declaration;
        }

        private JsonType buildType(XsdElementDeclaration declaration) {
            Content content = content(declaration);
            List<JsonChild> children = children(declaration);
            boolean order = content != Content.MIXED && (declaration.hasAny()
                || children.size() > 1 && children.stream().anyMatch(child -> declaration.isRepeatable(child.name())));
            return new JsonType(declaration, content, JsonPrimitive.of(declaration.getSimpleContentType()),
                textForm(content), attributes(declaration), children, order);
        }

        private static Content content(XsdElementDeclaration declaration) {
            if (declaration.hasSimpleType()) {
                return Content.SIMPLE;
            }
            if (declaration.isMixed()) {
                return Content.MIXED;
            }
            if (declaration.getSimpleContentType() != null) {
                return Content.SIMPLE_CONTENT;
            }
            if (!declaration.getChildElements().isEmpty() || declaration.hasAny()) {
                return Content.ELEMENT_ONLY;
            }
            return Content.EMPTY;
        }

        private TextForm textForm(Content content) {
            if (content == Content.SIMPLE && settings.plainTextHandling() != PlainTextHandling.ALWAYS_WRAP) {
                return TextForm.VALUE;
            }
            return getUndeclaredTextForm();
        }

        private List<JsonChild> children(XsdElementDeclaration parent) {
            // the declarations of the same name, in the order of the content model
            Map<XmlExpandedName, List<XsdElementDeclaration>> byName = new LinkedHashMap<>();
            for (XsdElementDeclaration child : parent.getChildElements()) {
                if (!child.isAbstract()) {
                    byName.computeIfAbsent(child.getName(), name -> new ArrayList<>()).add(child);
                }
            }
            Set<String> conflicts = conflicts(parent.getChildElements().stream().map(XsdElementDeclaration::getName));
            List<JsonChild> children = new ArrayList<>();
            byName.forEach((name, declarations) -> {
                boolean conflict = conflicts.contains(name.local());
                XsdElementDeclaration first = declarations.getFirst();
                boolean sameType = declarations.stream()
                    .allMatch(declaration -> typeKey(declaration).equals(typeKey(first)));
                boolean nillable = declarations.stream().anyMatch(XsdElementDeclaration::isNillable);
                children.add(new JsonChild(name, elementKey(name, conflict), declarations, sameType ? first : null,
                    cardinality(parent.isRepeatable(name)), parent.isRequired(name), nillable));
            });
            return children;
        }

        private Cardinality cardinality(boolean repeatable) {
            JsonStructure jsonStructure = settings.jsonStructure();
            return switch (jsonStructure) {
                case ENFORCE_ARRAY -> Cardinality.ARRAY;
                case SCHEMA_BASED -> repeatable ? Cardinality.ARRAY : Cardinality.SINGLE;
                case SINGLE_OR_ARRAY -> repeatable ? Cardinality.SINGLE_OR_ARRAY : Cardinality.SINGLE;
            };
        }

        /**
         * Returns the local names which occur with more than one namespace: their prefix is needed to tell the
         * elements or attributes apart (a prefix conflict).
         */
        private static Set<String> conflicts(Stream<XmlExpandedName> names) {
            Map<String, Set<String>> namespaces = new HashMap<>();
            names.forEach(name -> namespaces.computeIfAbsent(name.local(), local -> new HashSet<>()).add(name.uri()));
            Set<String> conflicts = new HashSet<>();
            namespaces.forEach((local, uris) -> {
                if (uris.size() > 1) {
                    conflicts.add(local);
                }
            });
            return conflicts;
        }

        /**
         * The key of an element: its local name, unless the prefix is kept, which is the one of the document.
         */
        private JsonKey elementKey(XmlExpandedName name, boolean conflict) {
            boolean omitPrefix = settings.elementPrefixHandling() == PrefixHandling.OMIT_IF_NO_CONFLICT && !conflict;
            if (omitPrefix || name.uri().isEmpty()) {
                return JsonKey.local(name.local());
            }
            return JsonKey.documentOrNone(name.local());
        }

        private List<JsonAttribute> attributes(XsdElementDeclaration element) {
            boolean omitFixed = settings.fixedAttributeHandling() != FixedAttributeHandling.KEEP_ORIGINAL;
            Set<String> conflicts = conflicts(element.getAttributes().stream().map(XsdAttributeDeclaration::getName));
            List<JsonAttribute> attributes = new ArrayList<>();
            for (XsdAttributeDeclaration attribute : element.getAttributes()) {
                boolean conflict = conflicts.contains(attribute.getName().local());
                boolean omitted = omitFixed && attribute.getFixedValue() != null;
                attributes.add(new JsonAttribute(attribute, attributeKey(attribute.getName(), conflict),
                    JsonPrimitive.of(attribute.getType()), omitted, attribute.isRequired() && !omitted));
            }
            return attributes;
        }

        /**
         * The key of an attribute: its local name, unless it has a namespace and its prefix is kept. Attributes of the
         * XML namespace always have the prefix {@code xml}. Otherwise {@link PrefixHandling#RETAIN_ORIGINAL} keeps the
         * prefix of the document ({@link PrefixRule#DOCUMENT}); {@link PrefixHandling#OMIT_IF_NO_CONFLICT} keeps a
         * prefix only if another attribute of the element has the same local name, and then prefers one the schema
         * documents bind to the namespace ({@link PrefixRule#SCHEMA}, see {@link Xsd#getPrefixes(String)}).
         */
        private JsonKey attributeKey(XmlExpandedName name, boolean conflict) {
            boolean retain = settings.attributePrefixHandling() == PrefixHandling.RETAIN_ORIGINAL;
            if (!(retain || conflict) || name.uri().isEmpty()) {
                return JsonKey.local(name.local());
            }
            if (Namespace.XML_NAMESPACE.getURI().equals(name.uri())) {
                return JsonKey.fixed(Namespace.XML_NAMESPACE.getPrefix(), name.local());
            }
            if (retain) {
                return JsonKey.document(name.local());
            }
            Set<String> schemaPrefixes = xsd.getPrefixes(name.uri());
            return JsonKey.schema(schemaPrefixes != null ? List.copyOf(schemaPrefixes) : List.of(), name.local());
        }

    }

}
