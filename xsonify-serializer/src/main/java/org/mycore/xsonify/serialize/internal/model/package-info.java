/**
 * The description of the JSON xsonify writes for the documents of a schema with given settings, see
 * {@link org.mycore.xsonify.serialize.internal.model.JsonModel}. The serializers and the JSON Schema generator are
 * built on it. The keys of the style ({@link org.mycore.xsonify.serialize.SerializerStyle}) are not part of the
 * description: the model describes attribute keys without the attribute prefix and doesn't contain the text, order
 * or mixed content keys; they are added by the serializers and the generator.
 * <p>
 * The model describes the output of xml2json exactly. json2xml reads it more leniently: it finds child elements and
 * attributes by their local name and doesn't check the keys against {@link
 * org.mycore.xsonify.serialize.internal.model.JsonKey}, so it accepts JSON the model doesn't describe, e.g. a key
 * with another prefix.
 * </p>
 * <p>
 * <strong>Internal:</strong> this package is not part of the API of xsonify. The module doesn't export it, and it
 * can change in any release without notice, also when xsonify is used on the class path. To share one description
 * between serializers and the generator, create them from each other, e.g.
 * {@link org.mycore.xsonify.serialize.JsonSchemaGenerator#JsonSchemaGenerator(org.mycore.xsonify.serialize.SerializerBase)}.
 * </p>
 */
package org.mycore.xsonify.serialize.internal.model;
