package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.List;

import org.apache.xerces.impl.dv.InvalidDatatypeValueException;
import org.apache.xerces.impl.dv.ValidatedInfo;
import org.apache.xerces.impl.dv.XSSimpleType;
import org.apache.xerces.impl.validation.ValidationState;
import org.apache.xerces.xs.StringList;
import org.apache.xerces.xs.XSConstants;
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
     * The values of the {@code xs:whiteSpace} facet: how whitespace in a value is normalized before it is checked.
     * Whitespace is the whitespace of XML: space, tab, carriage return and line feed.
     */
    public enum WhiteSpace {
        /**
         * Whitespace is kept.
         */
        PRESERVE,
        /**
         * Tabs and line breaks are replaced by spaces.
         */
        REPLACE,
        /**
         * Like {@link #REPLACE}, then runs of spaces are collapsed into one, and spaces at the start and the end are
         * removed.
         */
        COLLAPSE;

        /**
         * Normalizes a value as this facet value prescribes.
         *
         * @param value the value
         * @return the normalized value
         */
        public String apply(String value) {
            return switch (this) {
                case PRESERVE -> value;
                case REPLACE -> replace(value);
                case COLLAPSE -> collapse(value);
            };
        }

        private static String replace(String value) {
            StringBuilder result = null;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == '\t' || c == '\n' || c == '\r') {
                    if (result == null) {
                        result = new StringBuilder(value);
                    }
                    result.setCharAt(i, ' ');
                }
            }
            return result != null ? result.toString() : value;
        }

        private static String collapse(String value) {
            StringBuilder result = new StringBuilder(value.length());
            boolean space = false;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    space = !result.isEmpty();
                } else {
                    if (space) {
                        result.append(' ');
                        space = false;
                    }
                    result.append(c);
                }
            }
            return result.toString();
        }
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
     * <p>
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

    /**
     * Returns whether a value is valid for this type, as Xerces checks it: with all facets, after normalizing
     * whitespace. E.g. a value of an inherited enumeration can fail a pattern or a length facet the type adds.
     * Values of {@code xs:QName} and {@code xs:NOTATION} need the namespaces of a document; they, and values which
     * need the IDs or entities of a document, are taken as valid.
     *
     * @param value the value as written in a document
     * @return true if the value is valid
     */
    public boolean isValid(String value) {
        if (needsNamespaces(type)) {
            return true;
        }
        return validate(value, new ValidationState());
    }

    /**
     * @return the whiteSpace facet of this type, for a union the facet all its member types share, also those of
     * nested unions; null if they differ
     */
    private WhiteSpace getSharedWhiteSpace() {
        if (getVariety() != Variety.UNION) {
            return getWhiteSpace();
        }
        WhiteSpace shared = null;
        for (XsdSimpleTypeDefinition memberType : getMemberTypes()) {
            WhiteSpace whiteSpace = memberType.getSharedWhiteSpace();
            if (whiteSpace == null || (shared != null && shared != whiteSpace)) {
                return null;
            }
            shared = whiteSpace;
        }
        return shared;
    }

    /**
     * Returns whether a value can be a value of this type, to find the member type of a union value. Unlike
     * {@link #isValid(String)}, a type which needs the namespaces of a document checks the value as far as it can:
     * a {@code xs:QName} must have the form of one, with any prefix bound. Its enumeration compares namespaces too,
     * so a value of an enumeration of {@code xs:QName} is rejected.
     */
    private boolean accepts(String value) {
        if (!needsNamespaces(type)) {
            return isValid(value);
        }
        return validate(value, new AnyPrefixValidationState());
    }

    private boolean validate(String value, ValidationState context) {
        if (!(type instanceof XSSimpleType simpleType)) {
            return true;
        }
        // no IDs, ID references and entities of a document
        context.setExtraChecking(false);
        context.setFacetChecking(true);
        try {
            simpleType.validate(value, context, new ValidatedInfo());
            return true;
        } catch (InvalidDatatypeValueException | RuntimeException invalid) {
            // Xerces' parsers can fail with a RuntimeException, e.g. its Base64 decoder on a non-ASCII character
            return false;
        }
    }

    /**
     * A validation context which binds every prefix, to check the form of {@code xs:QName} values without the
     * namespaces of a document.
     */
    private static final class AnyPrefixValidationState extends ValidationState {

        @Override
        public String getURI(String prefix) {
            return prefix.isEmpty() ? null : "urn:xsonify:prefix:" + prefix;
        }

    }

    private static boolean needsNamespaces(XSSimpleTypeDefinition type) {
        XSSimpleTypeDefinition primitive = type.getPrimitiveType();
        if (primitive != null && (primitive.getBuiltInKind() == XSConstants.QNAME_DT
            || primitive.getBuiltInKind() == XSConstants.NOTATION_DT)) {
            return true;
        }
        XSSimpleTypeDefinition itemType = type.getItemType();
        if (itemType != null && needsNamespaces(itemType)) {
            return true;
        }
        XSObjectList memberTypes = type.getMemberTypes();
        for (int i = 0; memberTypes != null && i < memberTypes.getLength(); i++) {
            if (needsNamespaces((XSSimpleTypeDefinition) memberTypes.item(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * @return the {@code xs:whiteSpace} facet of the type, set by the type or inherited; {@link WhiteSpace#PRESERVE}
     * if there is none, e.g. for a union
     */
    public WhiteSpace getWhiteSpace() {
        String value = type.getLexicalFacetValue(XSSimpleTypeDefinition.FACET_WHITESPACE);
        if (value == null) {
            return WhiteSpace.PRESERVE;
        }
        return switch (value) {
            case "replace" -> WhiteSpace.REPLACE;
            case "collapse" -> WhiteSpace.COLLAPSE;
            default -> WhiteSpace.PRESERVE;
        };
    }

    /**
     * Normalizes the whitespace of a value as XML Schema does before it checks the value, by the
     * {@link #getWhiteSpace() whiteSpace facet}: the result is the value as a validator sees it, e.g. {@code "de"} for
     * the {@code xs:language} value {@code " de "}. A union has no whiteSpace facet of its own: a value of a union is
     * normalized by the whiteSpace facet all its member types share, otherwise by the first member type it is valid
     * for, and kept unchanged if it is valid for none. A member type which needs the namespaces of a document, like
     * {@code xs:QName}, is checked as far as possible without them: the form, not the namespace of the prefix. Its
     * enumeration can't be checked, so a member with an enumeration of {@code xs:QName} values is skipped.
     *
     * @param value the value as written in a document
     * @return the normalized value
     */
    public String normalize(String value) {
        if (getVariety() != Variety.UNION) {
            return getWhiteSpace().apply(value);
        }
        WhiteSpace shared = getSharedWhiteSpace();
        if (shared != null) {
            return shared.apply(value);
        }
        for (XsdSimpleTypeDefinition memberType : getMemberTypes()) {
            if (memberType.accepts(value)) {
                return memberType.normalize(value);
            }
        }
        return value;
    }

    /**
     * Returns the patterns ({@code xs:pattern}) a value of this type must match, as regular expressions of XML Schema
     * (see {@link XsdRegex}). A value must match every pattern of the list: the type and each type it is derived from
     * add one. The patterns of one derivation step are alternatives and are joined with {@code |} into one pattern.
     * The list also has the patterns of built-in types Xerces checks without a facet, e.g. {@code \i\c*} for
     * {@code xs:Name}, also those of the types they are derived from, e.g. the patterns of {@code xs:NCName} for
     * {@code xs:ID}.
     *
     * @return the patterns, empty if the type has none
     */
    public List<String> getPatterns() {
        List<String> result = new ArrayList<>();
        StringList patterns = type.getLexicalPattern();
        for (int i = 0; patterns != null && i < patterns.getLength(); i++) {
            result.add(patterns.item(i));
        }
        // usually inherited, but not by built-in types like xs:ID
        XsdSimpleTypeDefinition baseType = getVariety() == Variety.ATOMIC ? getBaseType() : null;
        if (baseType != null) {
            baseType.getPatterns().stream().filter(pattern -> !result.contains(pattern)).forEach(result::add);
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
