package org.mycore.xsonify.xml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * An implementation of the {@link XmlNamespaceDeclarationStrategy} that attempts to declare XML namespaces
 * at the nearest common ancestor of XML elements using the namespace.
 */
public class XmlNamespaceDeclarationAncestorStrategy implements XmlNamespaceDeclarationStrategy {

    @Override
    public void apply(Element element) throws XmlException {
        // key: prefix and uri (Namespace#equals ignores the prefix)
        Map<String, List<Element>> namespaceElementMap = new LinkedHashMap<>();
        Map<String, Namespace> namespaces = new LinkedHashMap<>();
        collect(element, namespaceElementMap, namespaces);
        for (Map.Entry<String, List<Element>> entry : namespaceElementMap.entrySet()) {
            Namespace namespace = namespaces.get(entry.getKey());
            List<Element> elements = entry.getValue();
            if (elements.size() == 1) {
                continue;
            }
            // find ancestor
            Element commonAncestor = findCommonAncestor(elements);
            if (commonAncestor == null) {
                throw new XmlException("Unable to find common ancestor for namespace " + namespace);
            }
            // Hoisting must not change a binding already in scope at the common ancestor.
            Namespace inScope = commonAncestor.getNamespace(namespace.getPrefix());
            if (inScope == null) {
                commonAncestor.addNamespaceDeclaration(namespace);
            } else if (!XmlNamespaces.same(inScope, namespace)) {
                continue;
            }
            for (Element namespaceElement : elements) {
                Element parent = namespaceElement.getParentElement();
                if (namespaceElement != commonAncestor && parent != null
                    && XmlNamespaces.same(parent.getNamespace(namespace.getPrefix()), namespace)) {
                    removeAdditionalDeclaration(namespaceElement, namespace);
                }
            }
        }
    }

    private static void removeAdditionalDeclaration(Element element, Namespace namespace) {
        List<Namespace> declarations = element.getAdditionalNamespaces();
        if (declarations.stream().noneMatch(declaration -> XmlNamespaces.same(declaration, namespace))) {
            return;
        }

        // JDOM removes the first declaration with the same URI.
        List<Namespace> original = new ArrayList<>(declarations);
        original.forEach(element::removeNamespaceDeclaration);
        for (Namespace declaration : original) {
            if (!XmlNamespaces.same(declaration, namespace)) {
                element.addNamespaceDeclaration(declaration);
            }
        }
    }

    /**
     * Recursively collects namespaces and associates them with the XML elements that introduce them.
     *
     * @param element             the current XML element being inspected
     * @param namespaceElementMap the XML elements that introduce a namespace, by {@link #key(Namespace)}
     * @param namespaces          the namespaces by {@link #key(Namespace)}
     */
    private void collect(Element element, Map<String, List<Element>> namespaceElementMap,
        Map<String, Namespace> namespaces) {
        for (Namespace namespace : element.getNamespacesIntroduced()) {
            if (namespace.getPrefix().isEmpty()) {
                // default namespace declarations belong to the element, moving them changes element namespaces
                continue;
            }
            String key = key(namespace);
            namespaces.putIfAbsent(key, namespace);
            namespaceElementMap.computeIfAbsent(key, k -> new ArrayList<>()).add(element);
        }
        for (Element childElement : element.getChildren()) {
            collect(childElement, namespaceElementMap, namespaces);
        }
    }

    private static String key(Namespace namespace) {
        return namespace.getPrefix() + " " + namespace.getURI();
    }

    /**
     * Identifies the nearest common ancestor element for a list of XML elements.
     *
     * @param elements a list of XML elements
     * @return the nearest common ancestor element, or null if no common ancestor exists
     */
    private Element findCommonAncestor(List<Element> elements) {
        Element ancestor = elements.getFirst();
        while (ancestor != null) {
            Element candidate = ancestor;
            if (elements.stream().allMatch(element -> candidate == element || candidate.isAncestor(element))) {
                break;
            }
            ancestor = ancestor.getParentElement();
        }
        return ancestor;
    }

}
