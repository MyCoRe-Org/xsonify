package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.List;

import org.apache.xerces.xs.XSObjectList;
import org.apache.xerces.xs.XSSimpleTypeDefinition;
import org.apache.xerces.xs.XSTypeDefinition;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * A simple type definition: the type of an attribute, of an element with a simple type, or of the simple content of
 * an element with a complex type.
 */
public final class XsdSimpleTypeDefinition {

    /**
     * The XML Schema namespace, which contains the built-in types.
     */
    public static final String XML_SCHEMA_NAMESPACE = "http://www.w3.org/2001/XMLSchema";

    /**
     * How the values of a simple type are built.
     */
    public enum Variety {
        /**
         * A single value, derived from a built-in type.
         */
        ATOMIC,
        /**
         * A whitespace separated list of values of the item type.
         */
        LIST,
        /**
         * A value of one of the member types.
         */
        UNION
    }

    private final XSSimpleTypeDefinition type;

    XsdSimpleTypeDefinition(XSSimpleTypeDefinition type) {
        this.type = type;
    }

    /**
     * @return the name of the type, or null if it is an anonymous type
     */
    public XmlExpandedName getName() {
        if (type.getAnonymous() || type.getName() == null) {
            return null;
        }
        return new XmlExpandedName(type.getName(), type.getNamespace() != null ? type.getNamespace() : "");
    }

    /**
     * @return true if this is a built-in type of XML Schema, like {@code xs:string} or {@code xs:int}
     */
    public boolean isBuiltIn() {
        return !type.getAnonymous() && XML_SCHEMA_NAMESPACE.equals(type.getNamespace());
    }

    /**
     * @return the type this type is derived from, or null for {@code xs:anySimpleType}
     */
    public XsdSimpleTypeDefinition getBaseType() {
        XSTypeDefinition baseType = type.getBaseType();
        if (baseType == null || baseType == type || baseType.getTypeCategory() != XSTypeDefinition.SIMPLE_TYPE) {
            return null;
        }
        return new XsdSimpleTypeDefinition((XSSimpleTypeDefinition) baseType);
    }

    /**
     * @return the variety; {@code xs:anySimpleType} counts as atomic
     */
    public Variety getVariety() {
        return switch (type.getVariety()) {
            case XSSimpleTypeDefinition.VARIETY_LIST -> Variety.LIST;
            case XSSimpleTypeDefinition.VARIETY_UNION -> Variety.UNION;
            default -> Variety.ATOMIC;
        };
    }

    /**
     * @return the type of the list items, or null if this isn't a list type
     */
    public XsdSimpleTypeDefinition getItemType() {
        XSSimpleTypeDefinition itemType = type.getItemType();
        return itemType != null ? new XsdSimpleTypeDefinition(itemType) : null;
    }

    /**
     * @return the member types of a union type, empty if this isn't a union type
     */
    public List<XsdSimpleTypeDefinition> getMemberTypes() {
        XSObjectList memberTypes = type.getMemberTypes();
        List<XsdSimpleTypeDefinition> result = new ArrayList<>(memberTypes.getLength());
        for (int i = 0; i < memberTypes.getLength(); i++) {
            result.add(new XsdSimpleTypeDefinition((XSSimpleTypeDefinition) memberTypes.item(i)));
        }
        return result;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof XsdSimpleTypeDefinition definition && definition.type == type;
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(type);
    }

    @Override
    public String toString() {
        XmlExpandedName name = getName();
        return name != null ? name.toString() : "anonymous simple type";
    }

}
