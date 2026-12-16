package org.mycore.xsonify.serialize;

import java.util.Objects;

/**
 * <p>Represents the style settings for serializing XML to JSON.</p>
 * This includes prefix settings, keys used in the generated JSON and other style-related settings.
 *
 * @param attributePrefix            Prefix for attributes in the resulting JSON.
 * @param xmlnsPrefix                Prefix for XML namespace declarations in the resulting JSON.
 * @param textKey                    Key used for text content in the resulting JSON.
 * @param mixedContentKey            Key used for mixed content in the resulting JSON.
 * @param mixedContentElementNameKey Key used for the element name in mixed content in the resulting JSON.
 * @param orderKey                   Key for the names of the child elements in document order. Only written if
 *                                   grouping the children by name changes their order.
 */
public record SerializerStyle(
    String attributePrefix,
    String xmlnsPrefix,
    String textKey,
    String mixedContentKey,
    String mixedContentElementNameKey,
    String orderKey
) {

    /**
     * Checks that no key is null. The canonical constructor changes whenever a key is added: use {@link #builder()}
     * or {@link #toBuilder()} to create a style.
     */
    public SerializerStyle {
        Objects.requireNonNull(attributePrefix, "attributePrefix");
        Objects.requireNonNull(xmlnsPrefix, "xmlnsPrefix");
        Objects.requireNonNull(textKey, "textKey");
        Objects.requireNonNull(mixedContentKey, "mixedContentKey");
        Objects.requireNonNull(mixedContentElementNameKey, "mixedContentElementNameKey");
        Objects.requireNonNull(orderKey, "orderKey");
    }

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
            "$order"
        );
    }

    /**
     * @return a builder starting with the default style
     */
    public static Builder builder() {
        return new Builder(new SerializerStyle());
    }

    /**
     * @return a builder starting with this style
     */
    public Builder toBuilder() {
        return new Builder(this);
    }

    /**
     * Builds a {@link SerializerStyle}. Each method sets the key of the same name.
     */
    public static final class Builder {

        private String attributePrefix;
        private String xmlnsPrefix;
        private String textKey;
        private String mixedContentKey;
        private String mixedContentElementNameKey;
        private String orderKey;

        private Builder(SerializerStyle style) {
            this.attributePrefix = style.attributePrefix();
            this.xmlnsPrefix = style.xmlnsPrefix();
            this.textKey = style.textKey();
            this.mixedContentKey = style.mixedContentKey();
            this.mixedContentElementNameKey = style.mixedContentElementNameKey();
            this.orderKey = style.orderKey();
        }

        public Builder attributePrefix(String attributePrefix) {
            this.attributePrefix = attributePrefix;
            return this;
        }

        public Builder xmlnsPrefix(String xmlnsPrefix) {
            this.xmlnsPrefix = xmlnsPrefix;
            return this;
        }

        public Builder textKey(String textKey) {
            this.textKey = textKey;
            return this;
        }

        public Builder mixedContentKey(String mixedContentKey) {
            this.mixedContentKey = mixedContentKey;
            return this;
        }

        public Builder mixedContentElementNameKey(String mixedContentElementNameKey) {
            this.mixedContentElementNameKey = mixedContentElementNameKey;
            return this;
        }

        public Builder orderKey(String orderKey) {
            this.orderKey = orderKey;
            return this;
        }

        /**
         * @return the style
         * @throws NullPointerException if a key is null
         */
        public SerializerStyle build() {
            return new SerializerStyle(attributePrefix, xmlnsPrefix, textKey, mixedContentKey,
                mixedContentElementNameKey, orderKey);
        }

    }

}
