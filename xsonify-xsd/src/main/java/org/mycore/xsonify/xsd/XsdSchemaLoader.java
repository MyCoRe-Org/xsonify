package org.mycore.xsonify.xsd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;

import org.apache.xerces.dom.DOMInputImpl;
import org.apache.xerces.impl.xs.XSImplementationImpl;
import org.apache.xerces.xs.XSLoader;
import org.apache.xerces.xs.XSModel;
import org.w3c.dom.DOMConfiguration;
import org.w3c.dom.DOMError;
import org.w3c.dom.DOMErrorHandler;
import org.w3c.dom.DOMLocator;
import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Loads a schema with Xerces into an {@link XSModel}. The locations of the schema documents are resolved with a
 * {@link SourceResolver}, so the same catalog or entity resolver as for the documents can be used.
 * <p>
 * Every schema error is fatal. The full schema checking (e.g. <i>Unique Particle Attribution</i>) is turned off, as
 * MyCoRe does for validation: its datamodel violates it, which doesn't matter for xsonify.
 * </p>
 */
final class XsdSchemaLoader {

    private static final String SCHEMA_FULL_CHECKING
        = "http://apache.org/xml/features/validation/schema-full-checking";

    private final SourceResolver sourceResolver;

    XsdSchemaLoader(SourceResolver sourceResolver) {
        this.sourceResolver = sourceResolver;
    }

    /**
     * Resolves the location of a schema document, as written in the schema, to its source.
     */
    @FunctionalInterface
    interface SourceResolver {

        InputSource resolve(DocumentReference reference) throws IOException, SAXException;

    }

    /**
     * The identifiers used to resolve a schema document, including the enclosing document's URI.
     */
    record DocumentReference(String systemId, String publicId, String baseUri) {
    }

    /**
     * The loaded schema.
     *
     * @param model     the schema component model
     * @param documents the references used to resolve the schema documents, starting with the root document
     */
    record Result(XSModel model, List<DocumentReference> documents) {
    }

    Result load(String schemaLocation) throws XsdParseException {
        List<String> errors = new ArrayList<>();
        DocumentReference root = new DocumentReference(schemaLocation, null, null);
        Set<DocumentReference> documents = new LinkedHashSet<>();
        documents.add(root);
        XSLoader loader = new XSImplementationImpl().createXSLoader(null);
        DOMConfiguration config = loader.getConfig();
        config.setParameter(SCHEMA_FULL_CHECKING, false);
        config.setParameter("error-handler", (DOMErrorHandler) error -> {
            if (error.getSeverity() != DOMError.SEVERITY_WARNING) {
                errors.add(format(error));
            }
            return true;
        });
        config.setParameter("resource-resolver", (LSResourceResolver) (type, namespaceUri, publicId, systemId,
            baseUri) -> {
            if (systemId == null || !XMLConstants.W3C_XML_SCHEMA_NS_URI.equals(type)) {
                // an xs:import without schemaLocation, or a DTD of a schema document: Xerces resolves it itself, as
                // the SAX parser does when the document is read again for its namespace declarations
                return null;
            }
            try {
                DocumentReference reference = new DocumentReference(systemId, publicId, baseUri);
                LSInput input = toInput(sourceResolver.resolve(reference), reference);
                documents.add(reference);
                return input;
            } catch (Exception exception) {
                errors.add("Unable to resolve " + systemId + ": " + exception);
                return null;
            }
        });
        XSModel model;
        try {
            model = loader.load(toInput(sourceResolver.resolve(root), root));
        } catch (Exception exception) {
            throw new XsdParseException("Unable to load schema " + schemaLocation, exception);
        }
        if (!errors.isEmpty() || model == null) {
            throw new XsdParseException("Invalid schema " + schemaLocation + ": " + String.join("; ", errors));
        }
        return new Result(model, List.copyOf(documents));
    }

    private static LSInput toInput(InputSource source, DocumentReference reference) {
        DOMInputImpl input = new DOMInputImpl();
        input.setPublicId(source.getPublicId() != null ? source.getPublicId() : reference.publicId());
        input.setSystemId(source.getSystemId());
        input.setBaseURI(reference.baseUri());
        input.setByteStream(source.getByteStream());
        input.setCharacterStream(source.getCharacterStream());
        input.setEncoding(source.getEncoding());
        return input;
    }

    private static String format(DOMError error) {
        DOMLocator location = error.getLocation();
        if (location == null || location.getUri() == null) {
            return error.getMessage();
        }
        return error.getMessage() + " (" + location.getUri() + ":" + location.getLineNumber() + ")";
    }

}
