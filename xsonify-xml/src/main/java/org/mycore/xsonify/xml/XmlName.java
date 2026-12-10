package org.mycore.xsonify.xml;

import java.util.Objects;
import java.util.function.Function;

import org.jdom2.Attribute;
import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * Represents an XML name that consists of a local part and a namespace, defined by the XML Namespaces specification.
 * <p>
 * The namespace includes a prefix and a namespace URI. If the namespace has a prefix, the qualified name of the XML
 * name will be in the form "prefix:localName". Otherwise, it will just be the local name.
 * </p>
 * <p>
 * Unlike {@link Namespace#equals(Object)}, two names are only equal if their prefixes are equal too. Use
 * {@link #expandedName()} to compare names regardless of the prefix.
 * </p>
 *
 * @param local     local name like 'title'
 * @param namespace namespace part with prefix and uri
 */
public record XmlName(String local, Namespace namespace) {

    /**
     * @param element the element
     * @return the name of the element
     */
    public static XmlName of(Element element) {
        return new XmlName(element.getName(), element.getNamespace());
    }

    /**
     * @param attribute the attribute
     * @return the name of the attribute
     */
    public static XmlName of(Attribute attribute) {
        return new XmlName(attribute.getName(), attribute.getNamespace());
    }

    /**
     * Returns the prefix of the namespace of this XML name.
     *
     * @return the namespace prefix
     */
    public String prefix() {
        return namespace.getPrefix();
    }

    /**
     * Returns the URI of the namespace of this XML name.
     *
     * @return the namespace URI
     */
    public String uri() {
        return namespace.getURI();
    }

    /**
     * Returns the qualified name of this XML name, which includes the namespace prefix (if it exists) and the local name.
     *
     * @return the qualified name
     */
    public XmlQualifiedName qualifiedName() {
        return new XmlQualifiedName(prefix(), local);
    }

    /**
     * Returns an {@link XmlExpandedName} object that represents the expanded name of this XML name.
     *
     * @return an XmlExpandedName that represents the expanded name
     */
    public XmlExpandedName expandedName() {
        return new XmlExpandedName(local, uri());
    }

    /**
     * Creates an instance of XmlName from a string representation of a qualified name and a function
     * that maps prefixes to namespace URIs.
     * The string should be in the format "prefix:localName" for names in a namespace,
     * or just "localName" for names not in a namespace.
     *
     * @param qualifiedName       the string representation of a qualified name
     * @param prefixToUriResolver a function that maps prefixes to namespace URIs
     * @return an instance of XmlName
     * @throws org.jdom2.IllegalNameException (an {@link IllegalArgumentException}) if JDOM rejects the namespace, for
     *                                        example if the resolver returns null or an empty URI for a prefixed name
     */
    public static XmlName of(String qualifiedName, Function<String, String> prefixToUriResolver) {
        XmlQualifiedName name = XmlQualifiedName.of(qualifiedName);
        String uri = prefixToUriResolver.apply(name.prefix());
        return new XmlName(name.localName(), Namespace.getNamespace(name.prefix(), uri));
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof XmlName(String local1, Namespace namespace1) && local.equals(local1)
            && XmlNamespaces.same(namespace, namespace1);
    }

    @Override
    public int hashCode() {
        return Objects.hash(local, XmlNamespaces.hash(namespace));
    }

    @Override
    public String toString() {
        return qualifiedName().toString();
    }

}
