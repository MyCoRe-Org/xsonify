package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import javax.xml.XMLConstants;

import org.apache.xerces.dom.DOMInputImpl;
import org.apache.xerces.impl.xs.XSImplementationImpl;
import org.apache.xerces.xs.XSLoader;
import org.apache.xerces.xs.XSModel;
import org.mycore.xsonify.xml.XmlDocumentLoader;
import org.w3c.dom.DOMConfiguration;
import org.w3c.dom.DOMError;
import org.w3c.dom.DOMErrorHandler;
import org.w3c.dom.DOMLocator;
import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.InputSource;

/**
 * Loads a schema with Xerces into an {@link XSModel}. Schema documents are resolved with an
 * {@link XmlDocumentLoader}, so the same catalog or entity resolver as before can be used.
 * <p>
 * Every schema error is fatal. The full schema checking (e.g. <i>Unique Particle Attribution</i>) is turned off, as
 * MyCoRe does for validation: its datamodel violates it, which doesn't matter for xsonify.
 * </p>
 */
final class XsdSchemaLoader {

    private static final String SCHEMA_FULL_CHECKING
        = "http://apache.org/xml/features/validation/schema-full-checking";

    private final XmlDocumentLoader documentLoader;

    XsdSchemaLoader(XmlDocumentLoader documentLoader) {
        this.documentLoader = documentLoader;
    }

    /**
     * The loaded schema.
     *
     * @param model             the schema component model
     * @param documentLocations the system ids of the schema documents, as they are written in the schema (e.g. in
     *                          {@code xs:import/@schemaLocation}), starting with the root document
     */
    record Result(XSModel model, List<String> documentLocations) {
    }

    Result load(String schemaLocation) throws XsdParseException {
        List<String> errors = new ArrayList<>();
        Set<String> documentLocations = new LinkedHashSet<>();
        documentLocations.add(schemaLocation);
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
                // the XmlParser does when the document is loaded again for the document map
                return null;
            }
            try {
                LSInput input = toInput(documentLoader.loadSource(systemId), publicId, baseUri);
                documentLocations.add(systemId);
                return input;
            } catch (Exception exception) {
                errors.add("Unable to resolve " + systemId + ": " + exception);
                return null;
            }
        });
        XSModel model;
        try {
            model = loader.load(toInput(documentLoader.loadSource(schemaLocation), null, null));
        } catch (Exception exception) {
            throw new XsdParseException("Unable to load schema " + schemaLocation, exception);
        }
        if (!errors.isEmpty() || model == null) {
            throw new XsdParseException("Invalid schema " + schemaLocation + ": " + String.join("; ", errors));
        }
        return new Result(model, List.copyOf(documentLocations));
    }

    private static LSInput toInput(InputSource source, String publicId, String baseUri) {
        DOMInputImpl input = new DOMInputImpl();
        input.setPublicId(source.getPublicId() != null ? source.getPublicId() : publicId);
        input.setSystemId(source.getSystemId());
        input.setBaseURI(baseUri);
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
