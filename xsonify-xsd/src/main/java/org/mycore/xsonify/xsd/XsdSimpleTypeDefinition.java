package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.List;

import org.apache.xerces.xs.StringList;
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

    /**
     * The constraining facets {@link #getFacet(Facet)} provides, besides the enumeration.
     */
    public enum Facet {
        /**
         * The exact length: characters, octets for binary types, or items for list types.
         */
        LENGTH(XSSimpleTypeDefinition.FACET_LENGTH),
        /**
         * The minimum length, counted like {@link #LENGTH}.
         */
        MIN_LENGTH(XSSimpleTypeDefinition.FACET_MINLENGTH),
        /**
         * The maximum length, counted like {@link #LENGTH}.
         */
        MAX_LENGTH(XSSimpleTypeDefinition.FACET_MAXLENGTH),
        /**
         * The inclusive lower bound of an ordered type.
         */
        MIN_INCLUSIVE(XSSimpleTypeDefinition.FACET_MININCLUSIVE),
        /**
         * The inclusive upper bound of an ordered type.
         */
        MAX_INCLUSIVE(XSSimpleTypeDefinition.FACET_MAXINCLUSIVE),
        /**
         * The exclusive lower bound of an ordered type.
         */
        MIN_EXCLUSIVE(XSSimpleTypeDefinition.FACET_MINEXCLUSIVE),
        /**
         * The exclusive upper bound of an ordered type.
         */
        MAX_EXCLUSIVE(XSSimpleTypeDefinition.FACET_MAXEXCLUSIVE);

        private final short xercesFacet;

        Facet(short xercesFacet) {
            this.xercesFacet = xercesFacet;
        }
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

    /**
     * Returns the value of a constraining facet in effect for this type: set by this type or inherited from a type it
     * is derived from, including the built-in types (e.g. {@code minInclusive} -128 of {@code xs:byte}).
     *
     * The value is in the canonical form of the type (e.g. {@code 0.0} for {@code <xs:minExclusive value="0"/>} of an
     * {@code xs:decimal}): Xerces keeps only the value of a facet, not how it is written. Unlike the values of
     * {@link #getEnumeration()}, which are kept as written.
     *
     * @param facet the facet
     * @return the value of the facet, or null if it doesn't constrain this type
     */
    public String getFacet(Facet facet) {
        if (!type.isDefinedFacet(facet.xercesFacet)) {
            return null;
        }
        return type.getLexicalFacetValue(facet.xercesFacet);
    }

    /**
     * Returns the values of the enumeration in effect for this type: set by this type or inherited from a type it is
     * derived from.
     * <p>
     * The values are as written in the schema, with the {@code whiteSpace} facet of the type applied (e.g.
     * {@code 01.50} of an {@code xs:decimal}). They are not in the canonical form like the values of
     * {@link #getFacet(Facet)}: an enumeration of a {@code xs:QName} or a union is only meaningful as written.
     * </p>
     *
     * @return the values of the enumeration, empty if the type has no enumeration
     */
    public List<String> getEnumeration() {
        StringList enumeration = type.getLexicalEnumeration();
        if (enumeration == null || enumeration.getLength() == 0) {
            return List.of();
        }
        List<String> result = new ArrayList<>(enumeration.getLength());
        for (int i = 0; i < enumeration.getLength(); i++) {
            result.add(enumeration.item(i));
        }
        return List.copyOf(result);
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
