package org.mycore.xsonify.serialize;

import org.mycore.xsonify.xsd.Xsd;

/**
 * Holds the schema, settings, and JSON style shared by the serializers.
 */
public abstract class SerializerBase {

    private final Xsd xsd;

    private final SerializerSettings settings;

    private final SerializerStyle style;

    /**
     * Constructs a {@code SerializerBase} with specified XML schema and settings.
     *
     * @param xsd      the XML schema definition used for serialization.
     * @param settings the serialization settings to control the conversion process.
     */
    public SerializerBase(Xsd xsd, SerializerSettings settings) {
        this(xsd, settings, new SerializerStyle());
    }

    /**
     * Constructs a {@code SerializerBase} with specific settings and a style configuration.
     *
     * @param xsd      the XML schema definition used for serialization.
     * @param settings the serialization settings to control the conversion process.
     * @param style    the style configuration for customizing output formatting.
     */
    public SerializerBase(Xsd xsd, SerializerSettings settings, SerializerStyle style) {
        this.xsd = xsd;
        this.settings = settings;
        this.style = style;
    }

    /**
     * Retrieves the XML schema definition associated with this serializer.
     *
     * @return the {@link Xsd} instance representing the schema.
     */
    public Xsd xsd() {
        return xsd;
    }

    /**
     * Retrieves the serialization settings used by this serializer.
     *
     * @return the {@link SerializerSettings} instance.
     */
    protected SerializerSettings settings() {
        return settings;
    }

    /**
     * Retrieves the style configuration used by this serializer.
     *
     * @return the {@link SerializerStyle} instance.
     */
    protected SerializerStyle style() {
        return style;
    }

}
