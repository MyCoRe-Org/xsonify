package org.mycore.xsonify.xml;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * An implementation of the {@link XmlNamespaceDeclarationStrategy} that declares all namespaces at the root
 * XML element.
 */
public class XmlNamespaceDeclarationRootStrategy implements XmlNamespaceDeclarationStrategy {

    @Override
    public void apply(Element element) throws XmlException {
        Map<String, Namespace> namespaces = new LinkedHashMap<>();
        List<Element> declarations = new ArrayList<>();
        // collect namespaces and elements which have a namespace declaration
        collect(element, namespaces, declarations);
        // JDOM removes declarations by URI, so rebuild the list to preserve the empty-prefix binding.
        for (Element declaration : declarations) {
            List<Namespace> original = new ArrayList<>(declaration.getAdditionalNamespaces());
            original.forEach(declaration::removeNamespaceDeclaration);
            for (Namespace namespace : original) {
                if (namespace.getPrefix().isEmpty()) {
                    declaration.addNamespaceDeclaration(namespace);
                }
            }
        }
        // move everything to the root
        for (Namespace namespace : namespaces.values()) {
            if (!XmlNamespaces.same(element.getNamespace(), namespace)) {
                element.addNamespaceDeclaration(namespace);
            }
        }
    }

    /**
     * Recursively collects namespaces and XML elements which have namespace declarations.
     *
     * @param element      the current XML element being inspected
     * @param namespaces   a map holding prefixes and their respective namespaces
     * @param declarations the XML elements with additional namespace declarations
     */
    private void collect(Element element, Map<String, Namespace> namespaces, List<Element> declarations)
        throws XmlException {
        if (!element.getAdditionalNamespaces().isEmpty()) {
            declarations.add(element);
        }
        for (Namespace localNamespace : element.getNamespacesIntroduced()) {
            if (localNamespace.getPrefix().isEmpty()) {
                // default namespace declarations belong to the element, moving them changes element namespaces
                continue;
            }
            Namespace namespace = namespaces.get(localNamespace.getPrefix());
            if (namespace == null) {
                namespaces.put(localNamespace.getPrefix(), localNamespace);
                continue;
            }
            if (localNamespace.getURI().equals(namespace.getURI())) {
                continue;
            }
            throw new XmlException("Duplicate prefix '" + localNamespace.getPrefix() + "' found for '" +
                namespace.getURI() + "' and '" + localNamespace.getURI() + "'. Unable to move namespace "
                + "declaration to the root element.");
        }
        for (Element childElement : element.getChildren()) {
            collect(childElement, namespaces, declarations);
        }
    }

}
