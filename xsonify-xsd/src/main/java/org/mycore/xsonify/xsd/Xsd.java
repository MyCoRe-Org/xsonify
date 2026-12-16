package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.xerces.xs.XSModel;
import org.jdom2.Namespace;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlPath;

/**
 * A loaded XML schema: the declarations of the elements which can appear in a document, with their content models,
 * attributes and simple types, the locations of the schema documents it consists of and the namespaces they
 * declare.
 * <p>
 * Instances are created by {@link XsdParser} and are immutable, so they can be shared between threads.
 * </p>
 */
public class Xsd {

    private final String targetNamespace;

    private final List<String> documentLocations;

    private final Map<XmlExpandedName, XsdElementDeclaration> globalElementDeclarations;

    private final List<XsdElementDeclaration> elementDeclarations;

    private final Map<String, Set<Namespace>> namespaces;

    private final Map<String, Set<String>> prefixesByUri;

    private final XSModel model;

    /**
     * @param targetNamespace           the target namespace of the root schema document, null or empty if it has none
     * @param documentLocations         the locations of the schema documents, starting with the root document
     * @param namespaces                the namespaces the schema documents declare, by prefix (unmodifiable)
     * @param globalElementDeclarations the global element declarations by name, in the order of the schema
     * @param elementDeclarations       all element declarations which can appear in a document
     * @param model                     the schema component model of Xerces, for validation
     */
    Xsd(String targetNamespace, List<String> documentLocations, Map<String, Set<Namespace>> namespaces,
        Map<XmlExpandedName, XsdElementDeclaration> globalElementDeclarations,
        List<XsdElementDeclaration> elementDeclarations, XSModel model) {
        this.targetNamespace = targetNamespace != null ? targetNamespace : Namespace.NO_NAMESPACE.getURI();
        this.documentLocations = List.copyOf(documentLocations);
        this.namespaces = namespaces;
        this.prefixesByUri = prefixesByUri(namespaces);
        this.globalElementDeclarations = Collections.unmodifiableMap(new LinkedHashMap<>(globalElementDeclarations));
        this.elementDeclarations = List.copyOf(elementDeclarations);
        this.model = model;
    }

    /**
     * @return the schema component model of Xerces, see {@link XsdValidator}
     */
    XSModel model() {
        return model;
    }

    private static Map<String, Set<String>> prefixesByUri(Map<String, Set<Namespace>> namespaces) {
        Map<String, Set<String>> prefixes = new LinkedHashMap<>();
        namespaces.forEach((prefix, prefixNamespaces) -> {
            if (!prefix.isEmpty()) {
                prefixNamespaces.forEach(namespace -> prefixes
                    .computeIfAbsent(namespace.getURI(), uri -> new LinkedHashSet<>()).add(prefix));
            }
        });
        prefixes.replaceAll((uri, uriPrefixes) -> Collections.unmodifiableSet(uriPrefixes));
        return Collections.unmodifiableMap(prefixes);
    }

    /**
     * @return the global element declarations, in the order of the schema
     */
    public Collection<XsdElementDeclaration> getGlobalElementDeclarations() {
        return globalElementDeclarations.values();
    }

    /**
     * @return all element declarations of the schema which can appear in a document: the global ones and the local
     * ones reachable from them
     */
    public List<XsdElementDeclaration> getElementDeclarations() {
        return elementDeclarations;
    }

    /**
     * @param name the expanded name of the element
     * @return the global element declaration, or null if there is none with this name
     */
    public XsdElementDeclaration getGlobalElementDeclaration(XmlExpandedName name) {
        return globalElementDeclarations.get(name);
    }

    /**
     * @param localName the local name of the element
     * @return the global element declarations with this local name, in any namespace
     */
    public List<XsdElementDeclaration> getGlobalElementDeclarations(String localName) {
        return globalElementDeclarations.values().stream()
            .filter(declaration -> declaration.getLocalName().equals(localName))
            .toList();
    }

    /**
     * Returns the declaration of a root element.
     *
     * @param rootName the name of the root element
     * @return the global element declaration
     * @throws XsdNoSuchNodeException if there is no global element declaration with this name
     */
    public XsdElementDeclaration resolveRootDeclaration(XmlName rootName) throws XsdNoSuchNodeException {
        XsdElementDeclaration declaration = globalElementDeclarations.get(rootName.expandedName());
        if (declaration == null) {
            throw new XsdNoSuchNodeException(rootName + " could not be found!");
        }
        return declaration;
    }

    /**
     * Resolves a child element relative to the declaration of its parent element. Resolving a document top-down
     * with this method resolves each element only once.
     *
     * @param parent    the declaration of the parent element
     * @param childName the name of the child element
     * @return the declaration of the child element; the first one if several declarations with the same type match
     * @throws XsdNoSuchNodeException    if no declaration matches and the content model has no {@code xs:any}
     * @throws XsdAnyException           if no declaration matches but an {@code xs:any} allows any element
     * @throws XsdAmbiguousNodeException if several declarations with different types match. This violates
     *                                   <i>Element Declarations Consistent</i>, the schema is invalid.
     */
    public XsdElementDeclaration resolveChildDeclaration(XsdElementDeclaration parent, XmlName childName)
        throws XsdNoSuchNodeException, XsdAnyException, XsdAmbiguousNodeException {
        List<XsdElementDeclaration> candidates = parent.getChildElements(childName.expandedName());
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        if (!candidates.isEmpty()) {
            XsdElementDeclaration first = candidates.get(0);
            if (candidates.stream().allMatch(first::hasSameType)) {
                return first;
            }
            throw new XsdAmbiguousNodeException(
                "Ambiguous element definition found for '" + childName.expandedName() + "': " + candidates);
        }
        if (parent.hasAny()) {
            throw new XsdAnyException(
                "element '" + childName + "' not found but xs:any matches in parent '" + parent.getName() + "'");
        }
        throw new XsdNoSuchNodeException(
            "element '" + childName + "' could not be found in parent '" + parent.getName() + "'");
    }

    /**
     * Resolves an attribute relative to the declaration of its element.
     *
     * @param element       the declaration of the element
     * @param attributeName the name of the attribute
     * @return the attribute declaration
     * @throws XsdNoSuchNodeException if the element has no such attribute and no {@code xs:anyAttribute}
     * @throws XsdAnyException        if the element has no such attribute, but an {@code xs:anyAttribute}
     */
    public XsdAttributeDeclaration resolveAttributeDeclaration(XsdElementDeclaration element, XmlName attributeName)
        throws XsdNoSuchNodeException, XsdAnyException {
        XsdAttributeDeclaration attribute = element.getAttribute(attributeName.expandedName());
        if (attribute != null) {
            return attribute;
        }
        if (element.hasAnyAttribute()) {
            throw new XsdAnyException("attribute '" + attributeName.expandedName() +
                "' not found but xs:anyAttribute matches in node '" + element.getName() + "'");
        }
        throw new XsdNoSuchNodeException("attribute '" + attributeName.expandedName() +
            "' could not be found in node '" + element.getName() + "'");
    }

    /**
     * Resolves the elements of a path from the root, with {@link #resolveRootDeclaration} and
     * {@link #resolveChildDeclaration}. Attributes of the path are ignored.
     *
     * @param path the path, e.g. {@code /mods:mods/mods:titleInfo/mods:title}
     * @return the element declarations from the root to the last element, empty if the path is empty
     * @throws XsdNoSuchNodeException    if an element of the path can't be found
     * @throws XsdAnyException           if an element of the path is the content of an {@code xs:any}
     * @throws XsdAmbiguousNodeException if an element of the path has several declarations with different types
     */
    public List<XsdElementDeclaration> resolveDeclarationPath(XmlPath path)
        throws XsdNoSuchNodeException, XsdAnyException, XsdAmbiguousNodeException {
        List<XsdElementDeclaration> declarations = new ArrayList<>();
        if (path.isEmpty()) {
            return declarations;
        }
        XsdElementDeclaration declaration = resolveRootDeclaration(path.root().name());
        declarations.add(declaration);
        for (int i = 1; i < path.size(); i++) {
            XmlPath.Node node = path.at(i);
            if (XmlPath.Type.ELEMENT.equals(node.type())) {
                declaration = resolveChildDeclaration(declaration, node.name());
                declarations.add(declaration);
            }
        }
        return declarations;
    }

    /**
     * Returns the target namespace of the root schema document.
     *
     * @return the target namespace, empty if it has none
     */
    public String getTargetNamespace() {
        return targetNamespace;
    }

    /**
     * Returns the locations of the schema documents, starting with the root document.
     *
     * @return the locations, as written in the schema (e.g. in {@code xs:import/@schemaLocation})
     */
    public List<String> getDocumentLocations() {
        return documentLocations;
    }

    /**
     * Collects the namespaces the schema documents declare, by prefix.
     *
     * @return the declared namespaces by prefix; a prefix can be bound to different namespaces in different documents
     */
    public LinkedHashMap<String, LinkedHashSet<Namespace>> collectNamespaces() {
        LinkedHashMap<String, LinkedHashSet<Namespace>> copy = new LinkedHashMap<>();
        namespaces.forEach((prefix, prefixNamespaces) -> copy.put(prefix, new LinkedHashSet<>(prefixNamespaces)));
        return copy;
    }

    /**
     * Collects the namespaces the schema documents bind to a prefix.
     *
     * @param prefix the prefix
     * @return the namespaces (unmodifiable), or null if no schema document declares the prefix
     */
    public Set<Namespace> collectNamespaces(String prefix) {
        return namespaces.get(prefix);
    }

    /**
     * Returns the prefixes the schema documents bind to a namespace. The default namespace has no prefix, so it isn't
     * included.
     *
     * @param uri the namespace URI
     * @return the prefixes (unmodifiable), in the order the schema documents declare them, or null if no schema
     * document binds a prefix to the namespace
     */
    public Set<String> getPrefixes(String uri) {
        return prefixesByUri.get(uri);
    }

    @Override
    public String toString() {
        return "targetNamespace: " + targetNamespace + ", global elements: " + globalElementDeclarations.keySet();
    }

}
