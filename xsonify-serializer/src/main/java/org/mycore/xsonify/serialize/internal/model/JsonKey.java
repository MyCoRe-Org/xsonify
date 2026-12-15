package org.mycore.xsonify.serialize.internal.model;

import java.util.List;
import java.util.Objects;

import org.jdom2.Element;
import org.jdom2.Namespace;

/**
 * The JSON key of an element or attribute, without the attribute prefix of the {@link
 * org.mycore.xsonify.serialize.SerializerStyle}. Some keys contain a namespace prefix which depends on the document,
 * so the model describes them as a rule: the local name and how it is prefixed. {@link #toKey(Namespace, Element)}
 * applies the rule to a document.
 *
 * @param prefixes   the fixed prefix for {@link PrefixRule#FIXED}, the prefixes the schema documents bind to the
 *                   namespace for {@link PrefixRule#SCHEMA} (in their order, possibly none), otherwise empty
 * @param localName  the local name of the element or attribute
 * @param prefixRule how the key is prefixed
 */
public record JsonKey(List<String> prefixes, String localName, PrefixRule prefixRule) {

    /**
     * How the local name of a key is prefixed.
     */
    public enum PrefixRule {
        /**
         * The key is the local name.
         */
        NONE,
        /**
         * The key is the fixed prefix, a colon and the local name, e.g. {@code xml:lang}.
         */
        FIXED,
        /**
         * The key is the prefix the document uses, a colon and the local name. For a qualified attribute, which
         * always has a prefix.
         */
        DOCUMENT,
        /**
         * The key is a prefix the schema documents bind to the namespace, a colon and the local name, e.g.
         * {@code xlink:type} for {@code attns0:type}. json2xml resolves such a prefix from the schema, so the JSON
         * doesn't need the declaration of the document's prefix. The prefix the document uses is kept if the schema
         * documents use it as well, if they don't bind the namespace to a prefix, or if the document binds each of
         * their prefixes to another namespace. For a qualified attribute, which always has a prefix.
         */
        SCHEMA,
        /**
         * The key is the qualified name the document uses: with prefix, or only the local name if the element uses
         * the default namespace.
         */
        DOCUMENT_OR_NONE
    }

    /**
     * Creates a key.
     */
    public JsonKey {
        prefixes = List.copyOf(prefixes);
        Objects.requireNonNull(localName);
        Objects.requireNonNull(prefixRule);
        boolean valid = switch (prefixRule) {
            case FIXED -> prefixes.size() == 1;
            case SCHEMA -> true;
            case NONE, DOCUMENT, DOCUMENT_OR_NONE -> prefixes.isEmpty();
        };
        if (!valid) {
            throw new IllegalArgumentException("PrefixRule.FIXED requires exactly one prefix, PrefixRule.SCHEMA "
                + "takes the prefixes of the schema, the other rules none");
        }
    }

    /**
     * @param localName the local name
     * @return a key which is the local name
     */
    public static JsonKey local(String localName) {
        return new JsonKey(List.of(), localName, PrefixRule.NONE);
    }

    /**
     * @param prefix    the prefix
     * @param localName the local name
     * @return a key with a fixed prefix
     */
    public static JsonKey fixed(String prefix, String localName) {
        return new JsonKey(List.of(prefix), localName, PrefixRule.FIXED);
    }

    /**
     * @param localName the local name
     * @return a key with the prefix the document uses
     */
    public static JsonKey document(String localName) {
        return new JsonKey(List.of(), localName, PrefixRule.DOCUMENT);
    }

    /**
     * @param localName the local name
     * @return a key which is the qualified name the document uses
     */
    public static JsonKey documentOrNone(String localName) {
        return new JsonKey(List.of(), localName, PrefixRule.DOCUMENT_OR_NONE);
    }

    /**
     * @param schemaPrefixes the prefixes the schema documents bind to the namespace, in their order
     * @param localName      the local name
     * @return a key with a prefix of the schema
     */
    public static JsonKey schema(List<String> schemaPrefixes, String localName) {
        return new JsonKey(schemaPrefixes, localName, PrefixRule.SCHEMA);
    }

    /**
     * @return the key if it doesn't depend on the document, otherwise null
     */
    public String fixedKey() {
        return switch (prefixRule) {
            case NONE -> localName;
            case FIXED -> prefixes.getFirst() + ":" + localName;
            case DOCUMENT, SCHEMA, DOCUMENT_OR_NONE -> null;
        };
    }

    /**
     * Builds the key of an element or attribute of a document.
     *
     * @param namespace the namespace of the element or attribute in the document, with the prefix the document uses
     * @param scope     the element whose namespace declarations are in scope: the element itself, or the element of
     *                  the attribute
     * @return the key
     */
    public String toKey(Namespace namespace, Element scope) {
        String documentPrefix = namespace.getPrefix();
        return switch (prefixRule) {
            case NONE -> localName;
            case FIXED -> fixedKey();
            case DOCUMENT, DOCUMENT_OR_NONE -> qualify(documentPrefix);
            case SCHEMA -> qualify(schemaPrefix(namespace, scope));
        };
    }

    private String schemaPrefix(Namespace namespace, Element scope) {
        if (prefixes.contains(namespace.getPrefix())) {
            return namespace.getPrefix();
        }
        for (String prefix : prefixes) {
            Namespace inScope = scope.getNamespace(prefix);
            if (inScope == null || inScope.getURI().equals(namespace.getURI())) {
                return prefix;
            }
        }
        return namespace.getPrefix();
    }

    private String qualify(String prefix) {
        return prefix.isEmpty() ? localName : prefix + ":" + localName;
    }

    /**
     * Checks if a key of a JSON object follows this rule.
     *
     * @param key the key, without the attribute prefix of the style
     * @return true if the key matches
     */
    public boolean matches(String key) {
        int colon = key.indexOf(':');
        String keyPrefix = colon < 0 ? null : key.substring(0, colon);
        String keyLocalName = colon < 0 ? key : key.substring(colon + 1);
        if (!localName.equals(keyLocalName) || (keyPrefix != null && keyPrefix.isEmpty())) {
            return false;
        }
        return switch (prefixRule) {
            case NONE -> keyPrefix == null;
            case FIXED -> prefixes.getFirst().equals(keyPrefix);
            case DOCUMENT, SCHEMA -> keyPrefix != null;
            case DOCUMENT_OR_NONE -> true;
        };
    }

    @Override
    public String toString() {
        return switch (prefixRule) {
            case NONE, FIXED -> fixedKey();
            case DOCUMENT, SCHEMA -> "*:" + localName;
            case DOCUMENT_OR_NONE -> "[*:]" + localName;
        };
    }

}
