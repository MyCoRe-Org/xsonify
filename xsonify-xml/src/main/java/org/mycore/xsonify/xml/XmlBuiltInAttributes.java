package org.mycore.xsonify.xml;

import java.util.Set;

import org.jdom2.Namespace;

/**
 * Provides a set of all XML and XML Schema Instance (XSI) built-in attributes.
 * <p>
 * This includes attributes from the "xml" namespace such as "lang",
 * "space", "base", and "id", and attributes from the "xsi" namespace such
 * as "type", "nil", "schemaLocation", and "noNamespaceSchemaLocation".
 * <p>
 * Each built-in attribute is represented as an XmlExpandedName, which is a
 * combination of the attribute's local name and namespace URI.
 */
public final class XmlBuiltInAttributes {

    /**
     * A set of all XML and XML Schema Instance (XSI) built-in attributes.
     * Each attribute is represented as an XmlExpandedName.
     */
    public static final Set<XmlExpandedName> BUILT_IN_ATTRIBUTES = Set.of(
        new XmlExpandedName("lang", Namespace.XML_NAMESPACE.getURI()),
        new XmlExpandedName("space", Namespace.XML_NAMESPACE.getURI()),
        new XmlExpandedName("base", Namespace.XML_NAMESPACE.getURI()),
        new XmlExpandedName("id", Namespace.XML_NAMESPACE.getURI()),

        new XmlExpandedName("type", XmlNamespaces.XML_SCHEMA_INSTANCE_URI),
        new XmlExpandedName("nil", XmlNamespaces.XML_SCHEMA_INSTANCE_URI),
        new XmlExpandedName("schemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI),
        new XmlExpandedName("noNamespaceSchemaLocation", XmlNamespaces.XML_SCHEMA_INSTANCE_URI));

    /**
     * Checks if the given attribute is a build-in attribute.
     * 
     * @param attributeName the attribute to check
     * @return true if so, otherwise false
     */
    public static boolean is(XmlExpandedName attributeName) {
        return BUILT_IN_ATTRIBUTES.contains(attributeName);
    }

}
