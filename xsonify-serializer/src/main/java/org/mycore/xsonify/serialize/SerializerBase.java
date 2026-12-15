package org.mycore.xsonify.serialize;

import java.util.Objects;

import org.mycore.xsonify.serialize.internal.model.JsonModel;
import org.mycore.xsonify.xsd.Xsd;

/**
 * Holds the schema, settings, and JSON style shared by the serializers, and the description of the JSON built from
 * them.
 * <p>
 * Serializers and the {@link JsonSchemaGenerator} created from another serializer (e.g.
 * {@link Json2XmlSerializer#Json2XmlSerializer(SerializerBase, Json2XmlSerializer.Options)}) share its schema,
 * settings and style, and the description built from them: they are guaranteed to work with the same JSON.
 * </p>
 * <p>
 * The class is sealed: the serializers are {@link Xml2JsonSerializer} and {@link Json2XmlSerializer}.
 * </p>
 */
public abstract sealed class SerializerBase permits Xml2JsonSerializer, Json2XmlSerializer {

    private final JsonModel model;

    private final SerializerStyle style;

    /**
     * Constructs a {@code SerializerBase} with specific settings and a style configuration.
     *
     * @param xsd      the XML schema definition used for serialization.
     * @param settings the serialization settings to control the conversion process.
     * @param style    the style configuration for customizing output formatting.
     */
    SerializerBase(Xsd xsd, SerializerSettings settings, SerializerStyle style) {
        this(new JsonModel(xsd, settings), style);
    }

    /**
     * Constructs a {@code SerializerBase} which shares the schema, settings, style and model of another serializer.
     *
     * @param serializer the other serializer
     */
    SerializerBase(SerializerBase serializer) {
        this(serializer.model(), serializer.style());
    }

    private SerializerBase(JsonModel model, SerializerStyle style) {
        this.model = Objects.requireNonNull(model);
        this.style = Objects.requireNonNull(style);
    }

    /**
     * Retrieves the XML schema definition associated with this serializer.
     *
     * @return the {@link Xsd} instance representing the schema.
     */
    public Xsd xsd() {
        return model.getXsd();
    }

    /**
     * @return the serialization settings used by this serializer
     */
    SerializerSettings settings() {
        return model.getSettings();
    }

    /**
     * @return the style configuration used by this serializer
     */
    SerializerStyle style() {
        return style;
    }

    /**
     * @return the description of the JSON for the schema and settings
     */
    JsonModel model() {
        return model;
    }

}
