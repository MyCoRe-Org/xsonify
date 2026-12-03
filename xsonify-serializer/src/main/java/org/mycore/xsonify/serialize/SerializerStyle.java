package org.mycore.xsonify.serialize;

/**
 * <p>Represents the style settings for serializing XML to JSON.</p>
 * This includes prefix settings, keys used in the generated JSON and other style-related settings.
 *
 * @param attributePrefix            Prefix for attributes in the resulting JSON.
 * @param xmlnsPrefix                Prefix for XML namespace declarations in the resulting JSON.
 * @param textKey                    Key used for text content in the resulting JSON.
 * @param mixedContentKey            Key used for mixed content in the resulting JSON.
 * @param mixedContentElementNameKey Key used for the element name in mixed content in the resulting JSON.
 * @param indexKey                   Key for the position of an element in its parent. Only read, for json written
 *                                   by xsonify 1.1, which retained the order of xs:sequence this way.
 * @param orderKey                   Key for the names of the child elements in document order. Only written if
 *                                   grouping the children by name changes their order.
 */
public record SerializerStyle(
    String attributePrefix,
    String xmlnsPrefix,
    String textKey,
    String mixedContentKey,
    String mixedContentElementNameKey,
    String indexKey,
    String orderKey
) {

    /**
     * Default constructor providing default style settings.
     */
    public SerializerStyle() {
        this(
            "@",
            "@xmlns",
            "$",
            "$content",
            "$name",
            "$index",
            "$order"
        );
    }

    /**
     * Constructor of xsonify 1.1, uses the default order key "$order".
     */
    public SerializerStyle(String attributePrefix, String xmlnsPrefix, String textKey, String mixedContentKey,
        String mixedContentElementNameKey, String indexKey) {
        this(attributePrefix, xmlnsPrefix, textKey, mixedContentKey, mixedContentElementNameKey, indexKey, "$order");
    }

}
