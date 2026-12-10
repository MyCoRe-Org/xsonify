package org.mycore.xsonify.xml;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;

import org.jdom2.Attribute;
import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * Helpers for JDOM {@link Namespace}s.
 * <p>
 * <b>Be aware:</b> {@link Namespace#equals(Object)} compares the URIs only, the prefixes are ignored. Use
 * {@link #same(Namespace, Namespace)} if the prefix matters.
 * </p>
 */
public final class XmlNamespaces {

    public static final String XML_SCHEMA_URI = "http://www.w3.org/2001/XMLSchema";

    public static final String XML_SCHEMA_INSTANCE_URI = "http://www.w3.org/2001/XMLSchema-instance";

    /**
     * The namespace bound to the {@code xmlns} prefix (JDOM keeps its constant private).
     */
    public static final Namespace XMLNS = Namespace.getNamespace("xmlns", "http://www.w3.org/2000/xmlns/");

    private XmlNamespaces() {
    }

    /**
     * Compares prefix and URI. JDOM interns namespaces, but namespaces created with
     * {@link Namespace#getNamespace(String, String)} are not guaranteed to be identical.
     *
     * @param namespace1 the first namespace, can be null
     * @param namespace2 the second namespace, can be null
     * @return true if both have the same prefix and URI, or both are null
     */
    public static boolean same(Namespace namespace1, Namespace namespace2) {
        if (namespace1 == namespace2) {
            return true;
        }
        if (namespace1 == null || namespace2 == null) {
            return false;
        }
        return namespace1.getPrefix().equals(namespace2.getPrefix())
            && namespace1.getURI().equals(namespace2.getURI());
    }

    /**
     * Hash code which fits {@link #same(Namespace, Namespace)}.
     *
     * @param namespace the namespace
     * @return the hash code of prefix and URI
     */
    public static int hash(Namespace namespace) {
        return Objects.hash(namespace.getPrefix(), namespace.getURI());
    }

    /**
     * Returns the namespace bound to one of the prefixes which are always bound: the empty prefix to no namespace,
     * {@code xml} and {@code xmlns}.
     *
     * @param prefix the prefix
     * @return the namespace, or null if the prefix is not one of these
     */
    public static Namespace getDefaultNamespace(String prefix) {
        return switch (prefix) {
            case "" -> Namespace.NO_NAMESPACE;
            case "xml" -> Namespace.XML_NAMESPACE;
            case "xmlns" -> XMLNS;
            default -> null;
        };
    }

    /**
     * @param namespace the namespace to check
     * @return true if the namespace is no namespace, the xml or the xmlns namespace
     */
    public static boolean isDefaultNamespace(Namespace namespace) {
        return same(Namespace.NO_NAMESPACE, namespace) || same(Namespace.XML_NAMESPACE, namespace)
            || same(XMLNS, namespace);
    }

    /**
     * Resolves a prefix like an XML parser does: the namespaces in scope of the element, then the prefixes which
     * are always bound.
     *
     * @param element the element
     * @param prefix  the prefix
     * @return the namespace, or null if the prefix is not bound
     */
    public static Namespace resolve(Element element, String prefix) {
        return getNamespacesInScope(element).getOrDefault(prefix, getDefaultNamespace(prefix));
    }

    /**
     * Collects the in-scope namespaces from the element outwards so URI lookups prefer the nearest binding.
     * Each element contributes its own namespace, its additional declarations and its qualified attributes in
     * that order. The reserved {@code xml} binding is first.
     *
     * @param element the element
     * @return the namespaces in scope of the element by prefix
     */
    public static LinkedHashMap<String, Namespace> getNamespacesInScope(Element element) {
        LinkedHashMap<String, Namespace> namespaces = new LinkedHashMap<>();
        namespaces.put(Namespace.XML_NAMESPACE.getPrefix(), Namespace.XML_NAMESPACE);
        for (Element current = element; current != null; current = current.getParentElement()) {
            namespaces.putIfAbsent(current.getNamespacePrefix(), current.getNamespace());
            current.getAdditionalNamespaces()
                .forEach(namespace -> namespaces.putIfAbsent(namespace.getPrefix(), namespace));
            for (Attribute attribute : current.getAttributes()) {
                if (!attribute.getNamespacePrefix().isEmpty()) {
                    namespaces.putIfAbsent(attribute.getNamespacePrefix(), attribute.getNamespace());
                }
            }
        }
        namespaces.putIfAbsent("", Namespace.NO_NAMESPACE);
        return namespaces;
    }

    /**
     * Collects the namespaces declared in a document (by the elements, their attributes and additional namespace
     * declarations), except the default namespaces (see {@link #isDefaultNamespace(Namespace)}).
     *
     * @param root the root element
     * @return the namespaces by prefix, a prefix can be bound to several namespaces
     */
    public static LinkedHashMap<String, LinkedHashSet<Namespace>> collect(Element root) {
        LinkedHashMap<String, LinkedHashSet<Namespace>> namespaces = new LinkedHashMap<>();
        collect(root, namespaces);
        return namespaces;
    }

    private static void collect(Element element, Map<String, LinkedHashSet<Namespace>> namespaces) {
        add(element.getNamespace(), namespaces);
        element.getAdditionalNamespaces().forEach(namespace -> add(namespace, namespaces));
        for (Attribute attribute : element.getAttributes()) {
            add(attribute.getNamespace(), namespaces);
        }
        for (Element child : element.getChildren()) {
            collect(child, namespaces);
        }
    }

    private static void add(Namespace namespace, Map<String, LinkedHashSet<Namespace>> namespaces) {
        if (isDefaultNamespace(namespace)) {
            return;
        }
        // same prefix: the set only has to distinguish the URIs, which is what Namespace#equals does
        namespaces.computeIfAbsent(namespace.getPrefix(), prefix -> new LinkedHashSet<>()).add(namespace);
    }

    /**
     * @param namespace the namespace
     * @return the namespace declaration as it is written in XML, e.g. {@code xmlns:mods="http://www.loc.gov/mods/v3"}
     */
    public static String toDeclaration(Namespace namespace) {
        return "xmlns" + (namespace.getPrefix().isEmpty() ? "" : ":" + namespace.getPrefix()) + "=\""
            + namespace.getURI().replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;") + "\"";
    }

}
