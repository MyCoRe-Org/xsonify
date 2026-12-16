package org.mycore.xsonify.serialize;

/**
 * Represents an exception that occurs during the xml->json or json->xml serialization processes.
 * <p>
 * This exception can be used to wrap and propagate any errors or abnormal
 * conditions that are encountered while serializing data.
 * </p>
 */
public class SerializationException extends Exception {

    // set once, by the innermost part of the JSON which knows it
    private String jsonPointer;

    /**
     * Constructs a new SerializationException with the specified detail message.
     *
     * @param message The detail message which is saved for later retrieval by the
     *                {@link #getMessage()} method.
     */
    public SerializationException(String message) {
        super(message);
    }

    /**
     * Constructs a new SerializationException with the specified cause.
     * <p>
     * This constructor is useful for exceptions that are little more than wrappers for other throwables.
     * </p>
     *
     * @param cause The cause (which is saved for later retrieval by the {@link #getCause()}
     *              method). A {@code null} value is permitted, and indicates that the cause
     *              is nonexistent or unknown.
     */
    public SerializationException(Throwable cause) {
        super(cause);
    }

    /**
     * Constructs a new SerializationException with the specified detail message and cause.
     * <p>
     * Note that the detail message associated with {@code cause} is <i>not</i> automatically
     * incorporated into this exception's detail message.
     * </p>
     *
     * @param message The detail message which is saved for later retrieval by the
     *                {@link #getMessage()} method.
     * @param throwable The cause (which is saved for later retrieval by the {@link #getCause()}
     *                  method). A {@code null} value is permitted, and indicates that the cause
     *                  is nonexistent or unknown.
     */
    public SerializationException(String message, Throwable throwable) {
        super(message, throwable);
    }

    /**
     * Returns where in the JSON the error is, if json2xml knows it: a JSON Pointer (RFC 6901) to the value which
     * can't be serialized, e.g. {@code /titleInfo/0/@lang}. A client can show the error at the field of the value.
     *
     * @return the JSON Pointer, or null if the error isn't at a value of the JSON
     */
    public String getJsonPointer() {
        return jsonPointer;
    }

    /**
     * Sets the JSON Pointer of the error, unless it is set already.
     *
     * @param jsonPointer the JSON Pointer
     * @return this exception
     */
    SerializationException atJsonPointer(String jsonPointer) {
        if (this.jsonPointer == null) {
            this.jsonPointer = jsonPointer;
        }
        return this;
    }

}
