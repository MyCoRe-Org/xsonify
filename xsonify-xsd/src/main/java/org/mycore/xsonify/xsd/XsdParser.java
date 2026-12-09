package org.mycore.xsonify.xsd;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlDocumentLoader;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlParseException;
import org.xml.sax.SAXException;

/**
 * The XsdParser class is responsible for parsing an XSD (XML Schema Definition)
 * schema file to generate a {@link Xsd} object.
 * <p>
 * The schema is loaded with Apache Xerces, which resolves imports, includes and redefines and checks the schema.
 * All schema documents are loaded with the given {@link XmlDocumentLoader}, e.g. through an XML catalog.
 * </p>
 * <p>Usage:</p>
 * <pre>{@code
 * XsdParser parser = new XsdParser(new XmlResourceDocumentLoader(new XmlSaxParser()));
 * Xsd xsd = parser.parse("path/to/schema.xsd");
 * }</pre>
 */
public class XsdParser {

    private final XmlDocumentLoader documentLoader;

    /**
     * Creates a new {@code XsdParser} with the specified {@link XmlDocumentLoader}.
     *
     * @param documentLoader the loader responsible for loading XML documents.
     */
    public XsdParser(XmlDocumentLoader documentLoader) {
        this.documentLoader = documentLoader;
    }

    /**
     * Parses an XSD schema file from a specified location and constructs an {@link Xsd} object.
     *
     * @param schemaLocation the location of the XSD schema file, typically a URL or file path.
     * @return the {@link Xsd} object representing the parsed schema.
     * @throws XsdParseException if the schema can't be loaded or is invalid.
     */
    public Xsd parse(String schemaLocation) throws XsdParseException {
        XsdSchemaLoader.Result schema = new XsdSchemaLoader(documentLoader).load(schemaLocation);

        // the schema documents, for the namespace prefixes they declare
        LinkedHashMap<String, XmlDocument> documentMap = new LinkedHashMap<>();
        for (String documentLocation : schema.documentLocations()) {
            try {
                documentMap.put(documentLocation, documentLoader.load(documentLocation));
            } catch (IOException | SAXException | XmlParseException exception) {
                throw new XsdParseException("Unable to load " + documentLocation, exception);
            }
        }
        String targetNamespace = documentMap.get(schemaLocation).getRoot().getAttribute("targetNamespace");

        XsdModelBuilder modelBuilder = new XsdModelBuilder(schema.model());
        Map<XmlExpandedName, XsdElementDeclaration> globalElementDeclarations = modelBuilder.build();
        return new Xsd(targetNamespace, documentMap, globalElementDeclarations, modelBuilder.getDeclarations());
    }

}
