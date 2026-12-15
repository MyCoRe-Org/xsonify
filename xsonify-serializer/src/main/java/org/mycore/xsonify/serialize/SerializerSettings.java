package org.mycore.xsonify.serialize;

import static org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy.MOVE_TO_COMMON_ANCESTOR;
import static org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling.*;
import static org.mycore.xsonify.serialize.SerializerSettings.JsonStructure.SCHEMA_BASED;
import static org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling.JSON_CONVERSION;
import static org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration.ADD_IF_XS_ANY;
import static org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling.SIMPLIFY_SIMPLETYPE;
import static org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling.OMIT_IF_NO_CONFLICT;
import static org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy.USE_EMPTY;

/**
 * Provides a comprehensive configuration mechanism for the xml2json/json2xml
 * serialization process. This configuration details how various aspects of the XML content should be
 * represented in the resulting JSON structure and vise versa.
 *
 * @param omitRootElement                        Determines whether to include the root element in the resulting JSON.
 * @param namespaceDeclaration                   Indicates whether to add namespace information, such as the @xmlns prefix, to the resulting JSON.
 * @param normalizeText                          Specifies whether text content should be normalized (whitespace stripping).
 * @param elementPrefixHandling                  Specifies the strategy for handling namespace prefixes in element names, according to the rules defined in {@link PrefixHandling}.
 * @param attributePrefixHandling                Specifies the strategy for handling namespace prefixes in attribute names, according to the rules defined in {@link PrefixHandling}.
 * @param jsonStructure                          Defines the strategy for structuring the resulting JSON.
 * @param plainTextHandling                      Specifies how plain text content is handled in the resulting JSON.
 * @param mixedContentHandling                   Specifies how to handle mixed content once it's detected.
 * @param additionalNamespaceDeclarationStrategy Specifies how to optimize namespaces declaration if the namespace information is omitted (namespaceHandling is set to OMIT)
 * @param xsAnyNamespaceStrategy                 Strategy for applying namespaces in 'xs:any' content if namespace declaration is omitted.
 * @param fixedAttributeHandling                 Defines handling for fixed attributes.
 * @param emptyValueHandling                     Specifies whether json2xml writes empty values of optional elements
 *                                               and attributes.
 */
public record SerializerSettings(
    boolean omitRootElement,
    NamespaceDeclaration namespaceDeclaration,
    boolean normalizeText,
    PrefixHandling elementPrefixHandling,
    PrefixHandling attributePrefixHandling,
    JsonStructure jsonStructure,
    PlainTextHandling plainTextHandling,
    MixedContentHandling mixedContentHandling,
    AdditionalNamespaceDeclarationStrategy additionalNamespaceDeclarationStrategy,
    XsAnyNamespaceStrategy xsAnyNamespaceStrategy,
    FixedAttributeHandling fixedAttributeHandling,
    EmptyValueHandling emptyValueHandling) {

    /**
     * Determines if XML namespaces are represented in the JSON output. This does not affect namespace prefixes. See
     * {@link PrefixHandling} for that.
     */
    public enum NamespaceDeclaration {

        /**
         * Include namespace declarations in the resulting JSON.
         * The namespaces will be represented based on the original XML.
         */
        ADD,
        /**
         * Exclude all namespace declarations from the resulting JSON.
         * Any XML namespace declarations will be omitted.
         */
        OMIT,
        /**
         * <p>Include namespace declarations for content of 'xs:any'. Omits all other.</p>
         * <p>This is the default setting cause the namespace of 'xs:any' content can't be recovered in the json2xml
         * serialisation process.</p>
         */
        ADD_IF_XS_ANY

    }

    /**
     * Determines the strategy for handling namespace prefixes in the resulting JSON.
     */
    public enum PrefixHandling {
        /**
         * Retains the namespace prefixes as they are in the source XML file.
         */
        RETAIN_ORIGINAL,
        /**
         * Omits the namespace prefix only if it's certain there's no naming conflict.
         * <p>This option assesses the scope of XML attributes and XML elements to prevent ambiguity.</p>
         * <p>For instance, with attributes <code>@xlink:lang</code> and <code>@xml:lang</code> within the same scope,
         * prefixes can't be omitted to avoid creating duplicate 'lang' attributes on the same element.
         * But, if there's only <code>@xml:lang</code> in scope, the prefix can be omitted without causing confusion.</p>
         */
        OMIT_IF_NO_CONFLICT
    }

    /**
     * Defines how children of an element are represented in the resulting JSON,
     * either wrapped as a JSON object or as a JSON array.
     */
    public enum JsonStructure {
        /**
         * Children are always represented as arrays, regardless of their count.
         */
        ENFORCE_ARRAY,
        /**
         * <p>The representation of children is determined by their count within a single parent element.</p>
         * If a parent element has only a single child, that child is represented as an object.
         * If a parent element has multiple children, they are represented as an array.
         */
        SINGLE_OR_ARRAY,
        /**
         * <p>The representation of children is determined by their defined occurrences in the schema.</p>
         * If the schema indicates that a child element can appear multiple times, it is represented as an array.
         * Otherwise, it is represented as an object.
         */
        SCHEMA_BASED
    }

    /**
     * <p>Defines the strategy for handling plain text in the resulting JSON. Text can be either wrapped or simplified.</p>
     * <p>If a text is wrapped the json key is set by the {@link SerializerStyle#textKey()}.</p>
     * <b>Example:</b>
     * <pre>
     * {@code
     * <message>Hello, World!</message>
     *
     * Wrapped:
     *   "message": {
     *     "$": "Hello, World!"
     *   }
     * Simplified:
     *   "message": "Hello, World!"
     * }
     * </pre>
     */
    public enum PlainTextHandling {
        /**
         * Text is always wrapped.
         */
        ALWAYS_WRAP,
        /**
         * Text will be simplified if it's of type xs:simpleType. This includes all built-in datatypes of XML
         * Schema.
         */
        SIMPLIFY_SIMPLETYPE,
        /**
         * Text will be simplified if:
         * <ul>
         *     <li>is of type xs:simpleContent</li>
         *     <li>if an element only contains text - no attributes and no namespaces</li>
         * </ul>
         */
        SIMPLIFY_IF_POSSIBLE
    }

    /**
     * Defines the strategy for handling mixed content once it's detected in the XML source.
     */
    public enum MixedContentHandling {
        /**
         * The mixed content is written as an XML string, normalized if {@link SerializerSettings#normalizeText()} is
         * set.
         */
        UTF_8_ENCODING,
        /**
         * The mixed content is converted into JSON format.
         */
        JSON_CONVERSION
    }

    /**
     * <p>Determines the strategy for managing additional namespace declarations in the resulting XML.</p>
     * <p>This strategy is only used:</p>
     * <ul>
     *     <li>if {@link NamespaceDeclaration#OMIT} or {@link NamespaceDeclaration#ADD_IF_XS_ANY} is set</li>
     *     <li>in the JSON -> XML serialisation process</li>
     * </ul>
     */
    public enum AdditionalNamespaceDeclarationStrategy {
        /**
         * No special handling of namespaces is performed. Namespaces remain in their original positions.
         */
        NONE,
        /**
         * Namespace declarations from all child elements are moved to the root element.
         * This approach can help centralize namespace management and make the resulting XML cleaner.
         */
        MOVE_TO_ROOT,
        /**
         * Namespace declarations are moved to the nearest common ancestor of elements using those namespaces.
         * This can help to reduce namespace declaration redundancy.
         */
        MOVE_TO_COMMON_ANCESTOR
    }

    /**
     * Determines the strategy on how to apply a namespace for 'xs:any' content.
     * <p>
     * This strategy is only used:
     * <ul>
     *     <li>if {@link NamespaceDeclaration#OMIT} is set</li>
     *     <li>in the JSON -> XML serialisation process</li>
     * </ul>
     * Due to the lack of an element declaration it is impossible to determine what namespace to use for an element.
     */
    public enum XsAnyNamespaceStrategy {
        /**
         * The elements use an EMPTY namespace.
         * <pre>
         * {@code
         *     <mods:accessCondition>
         *         <access>...</access>
         *     </mods:accessCondition>
         * }
         * </pre>
         */
        USE_EMPTY,
        /**
         * The elements use the parent namespace.
         * <pre>
         * {@code
         *     <mods:accessCondition>
         *         <mods:access>...</mods:access>
         *     </mods:accessCondition>
         * }
         * </pre>
         */
        USE_PARENT
    }

    /**
     * Defines strategies for handling fixed attributes.
     */
    public enum FixedAttributeHandling {

        /**
         * Retains fixed attributes as they appear in the original XML, including in both JSON and XML outputs.
         */
        KEEP_ORIGINAL,

        /**
         * Completely removes fixed attributes from both JSON and XML outputs.
         */
        OMIT_FULLY,

        /**
         * Removes fixed attributes from the JSON output while restoring them in the XML output.
         */
        OMIT_IN_JSON
    }

    /**
     * Defines how json2xml handles empty values: an empty string as the value of an element or attribute, an object
     * without content, an array whose items are all empty. A form leaves them when a field is cleared, and they would
     * write empty elements and attributes, which are often invalid. xml2json isn't affected.
     */
    public enum EmptyValueHandling {

        /**
         * Empty values are written: an empty element or attribute.
         */
        KEEP,

        /**
         * Empty values which can be left out aren't written. An element is empty if it has no text, only empty child
         * elements, and no attribute with content: an attribute with an empty value, {@code xsi:nil="false"}, the
         * fixed value of a required attribute or a fixed value json2xml restores
         * ({@link FixedAttributeHandling#OMIT_IN_JSON}) isn't content.
         * So emptiness propagates to the parents. {@code null} of an element which isn't nillable is a cleared,
         * empty element, also if its type has empty content; of a nillable one it is still {@code xsi:nil}. Empty
         * items of a list are dropped. (With both settings, {@code null} of an attribute or text is an empty value,
         * and a {@code null} item of a list is no item.)
         * <p>
         * An optional attribute with an empty value is left out. An empty child element is left out, unless it is the
         * last one of a required child, or the children can be valid with it, but not without it, e.g. the selected
         * element of a required choice. If that can't be determined, e.g. for a content model too large to check,
         * the empty child elements are kept. Never empty are: elements whose type has empty content (the object is
         * the element) unless they are {@code null}, nil elements, and content of {@code xs:any}. The root element is
         * always written.
         * </p>
         */
        OMIT_OPTIONAL

    }

    // Default values.
    public static final boolean DEFAULT_OMIT_ROOT_ELEMENT = true;
    public static final NamespaceDeclaration DEFAULT_NAMESPACE_HANDLING = ADD_IF_XS_ANY;
    public static final boolean DEFAULT_NORMALIZE_TEXT = true;
    public static final PrefixHandling DEFAULT_ELEMENT_PREFIX_HANDLING = OMIT_IF_NO_CONFLICT;
    public static final PrefixHandling DEFAULT_ATTRIBUTE_PREFIX_HANDLING = OMIT_IF_NO_CONFLICT;
    public static final JsonStructure DEFAULT_JSON_STRUCTURE = SCHEMA_BASED;
    public static final PlainTextHandling DEFAULT_PLAIN_TEXT_HANDLING = SIMPLIFY_SIMPLETYPE;
    public static final MixedContentHandling DEFAULT_MIXED_CONTENT_HANDLING = JSON_CONVERSION;
    public static final AdditionalNamespaceDeclarationStrategy DEFAULT_ADDITIONAL_NAMESPACE_DECLARATION_STRATEGY
        = MOVE_TO_COMMON_ANCESTOR;
    public static final XsAnyNamespaceStrategy DEFAULT_XS_ANY_NAMESPACE_STRATEGY = USE_EMPTY;
    public static final FixedAttributeHandling DEFAULT_FIXED_ATTRIBUTE_HANDLING = KEEP_ORIGINAL;
    public static final EmptyValueHandling DEFAULT_EMPTY_VALUE_HANDLING = EmptyValueHandling.KEEP;

    /**
     * Constructs a new instance of {@code SerializerSettings} with default configuration values.
     */
    public SerializerSettings() {
        this(
            DEFAULT_OMIT_ROOT_ELEMENT,
            DEFAULT_NAMESPACE_HANDLING,
            DEFAULT_NORMALIZE_TEXT,
            DEFAULT_ELEMENT_PREFIX_HANDLING,
            DEFAULT_ATTRIBUTE_PREFIX_HANDLING,
            DEFAULT_JSON_STRUCTURE,
            DEFAULT_PLAIN_TEXT_HANDLING,
            DEFAULT_MIXED_CONTENT_HANDLING,
            DEFAULT_ADDITIONAL_NAMESPACE_DECLARATION_STRATEGY,
            DEFAULT_XS_ANY_NAMESPACE_STRATEGY,
            DEFAULT_FIXED_ATTRIBUTE_HANDLING,
            DEFAULT_EMPTY_VALUE_HANDLING);
    }

}
