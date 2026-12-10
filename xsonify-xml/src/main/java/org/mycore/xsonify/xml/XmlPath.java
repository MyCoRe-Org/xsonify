package org.mycore.xsonify.xml;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.jdom2.Attribute;
import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * The path of an element or attribute as a list of names, e.g. {@code /mods:mods/mods:titleInfo/@xlink:type}. It's not
 * evaluated against a document (it has no predicates or positions), but used to look up the declaration of an element
 * or attribute in a schema and to describe a node in messages.
 * <p>
 * Example usage:
 * <pre>
 *     XmlPath path = XmlPath.of(element);
 *     for (XmlPath.Node node : path) {
 *         // process node
 *     }
 * </pre>
 *
 * @param nodes the nodes of the path, from the root to the element or attribute
 */
public record XmlPath(List<Node> nodes) implements Iterable<XmlPath.Node> {

    /**
     * Enum defining types of XML nodes that can be handled by XmlPath.
     */
    public enum Type {
        ELEMENT, ATTRIBUTE;
    }

    /**
     * Creates a path of the given nodes.
     *
     * @param nodes the nodes of the path, from the root to the element or attribute
     */
    public XmlPath {
        nodes = List.copyOf(nodes);
    }

    /**
     * Checks if the path is empty.
     *
     * @return {@code true} if empty, otherwise {@code false}
     */
    public boolean isEmpty() {
        return this.nodes.isEmpty();
    }

    /**
     * Returns the number of nodes in the path.
     *
     * @return the size of the path
     */
    public int size() {
        return this.nodes.size();
    }

    /**
     * Returns the root node (first node in the path).
     *
     * @return the root node, or {@code null} if empty
     */
    public Node root() {
        return this.nodes.isEmpty() ? null : this.nodes.getFirst();
    }

    /**
     * Returns the last node in the path.
     *
     * @return the last node, or {@code null} if empty
     */
    public Node last() {
        return this.nodes.isEmpty() ? null : this.nodes.getLast();
    }

    /**
     * Retrieves the node at the specified index.
     *
     * @param index the index of the node
     * @return the node at the given index
     */
    public Node at(int index) {
        return this.nodes.get(index);
    }

    @Override
    public Iterator<Node> iterator() {
        return nodes.iterator();
    }

    /**
     * Returns a new XmlPath that represents the relative path from the given base.
     * For instance, if this path is /a/b/c/d and base is /a/b, then the method returns /c/d.
     *
     * @param base the base path to subtract
     * @return the relative XmlPath
     * @throws IllegalArgumentException if the base path is not a prefix of this path
     */
    public XmlPath relativeTo(XmlPath base) {
        if (base.size() > this.size()) {
            throw new IllegalArgumentException("Base path is longer than the current path.");
        }
        for (int i = 0; i < base.size(); i++) {
            if (!this.at(i).equals(base.at(i))) {
                throw new IllegalArgumentException("Base path is not a prefix of the current path.");
            }
        }
        return new XmlPath(this.nodes.subList(base.size(), this.size()));
    }

    @Override
    public String toString() {
        return toString((node) -> node.name.toString());
    }

    /**
     * Returns a string representation of the path, ignoring namespace prefixes.
     *
     * @return the string representation without prefixes
     */
    public String toStringIgnorePrefix() {
        return toString((node) -> node.name.local());
    }

    private String toString(Function<Node, String> nameResolver) {
        StringBuilder sb = new StringBuilder();
        nodes.forEach(node -> {
            sb.append("/");
            if (Type.ATTRIBUTE.equals(node.type)) {
                sb.append("@");
            }
            sb.append(nameResolver.apply(node));
        });
        return sb.toString();
    }

    /**
     * Create an XmlPath instance based on the specified element.
     *
     * @param element the element to generate the path from
     * @return a new XmlPath representing the hierarchy of the specified element
     */
    public static XmlPath of(Element element) {
        return new XmlPath(elementNodes(element));
    }

    private static List<Node> elementNodes(Element element) {
        List<Node> nodes = new ArrayList<>();
        for (Element current = element; current != null; current = current.getParentElement()) {
            nodes.add(new Node(XmlName.of(current), Type.ELEMENT));
        }
        return nodes.reversed();
    }

    /**
     * Create an XmlPath instance based on the specified attribute.
     *
     * @param attribute the attribute to generate the path from
     * @return a new XmlPath representing the hierarchy of the specified attribute
     */
    public static XmlPath of(Attribute attribute) {
        List<Node> nodes = new ArrayList<>(elementNodes(attribute.getParent()));
        nodes.add(new Node(XmlName.of(attribute), Type.ATTRIBUTE));
        return new XmlPath(nodes);
    }

    /**
     * Create an XmlPath instance based on the specified string path. Be aware that omitting the namespace map will
     * lead to an unqualified path.
     *
     * @param path the string representation of the path
     * @return a new XmlPath representing the given path
     */
    public static XmlPath of(String path) {
        return of(path, Map.of());
    }

    /**
     * Create an XmlPath instance based on the specified string path.
     *
     * @param path         the string representation of the path
     * @param namespaceMap a map of namespaces used in the path
     * @return a new XmlPath representing the given path
     */
    public static XmlPath of(String path, Map<String, Namespace> namespaceMap) {
        List<Node> nodes = new ArrayList<>();
        for (String s : path.split("/")) {
            if (!s.isEmpty()) {
                nodes.add(createNode(s, namespaceMap));
            }
        }
        return new XmlPath(nodes);
    }

    private static Node createNode(String name, Map<String, Namespace> namespaceMap) {
        Type type = name.startsWith("@") ? Type.ATTRIBUTE : Type.ELEMENT;
        String qualifiedName = Type.ATTRIBUTE.equals(type) ? name.substring(1) : name;
        return new Node(getName(qualifiedName, type, namespaceMap), type);
    }

    private static XmlName getName(String qualifiedName, Type type, Map<String, Namespace> namespaceMap) {
        return XmlName.of(qualifiedName, prefix -> {
            if (Type.ATTRIBUTE.equals(type) && prefix.isEmpty()) {
                return Namespace.NO_NAMESPACE.getURI();
            }
            Namespace namespace = namespaceMap.get(prefix);
            if (namespace != null) {
                return namespace.getURI();
            }
            Namespace defaultNamespace = XmlNamespaces.getDefaultNamespace(prefix);
            if (defaultNamespace != null) {
                return defaultNamespace.getURI();
            }
            throw new RuntimeException("Unable to get namespace uri for '" + qualifiedName + "'.");
        });
    }

    /**
     * Represents a node in the path.
     * 
     * @param name of the node e.g. mods:titleInfo
     * @param type of the node either element or attribute
     */
    public record Node(XmlName name, Type type) {

        public boolean isAttribute() {
            return Type.ATTRIBUTE.equals(type);
        }

        public boolean isElement() {
            return Type.ELEMENT.equals(type);
        }

    }

}
