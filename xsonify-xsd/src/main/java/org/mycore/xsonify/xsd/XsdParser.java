package org.mycore.xsonify.xsd;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.xerces.impl.XMLEntityManager;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.XsdSchemaLoader.DocumentReference;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.ext.EntityResolver2;

/**
 * The XsdParser class is responsible for parsing an XSD (XML Schema Definition)
 * schema file to generate a {@link Xsd} object.
 * <p>
 * The schema is loaded with Apache Xerces, which resolves imports, includes and redefines and checks the schema.
 * The locations of all schema documents are resolved with the given {@link EntityResolver}, e.g. an XML catalog.
 * </p>
 * <p>Usage:</p>
 * <pre>{@code
 * XsdParser parser = new XsdParser(XsdUtil.createCatalogResolver("catalog.xml"));
 * Xsd xsd = parser.parse("path/to/schema.xsd");
 * }</pre>
 */
public class XsdParser {

    private final EntityResolver entityResolver;

    /**
     * Creates a new {@code XsdParser} with the specified {@link EntityResolver}.
     *
     * @param entityResolver resolves the locations of the schema documents (as they are written in the schema, e.g.
     *                       in {@code xs:import/@schemaLocation}) to their sources
     */
    public XsdParser(EntityResolver entityResolver) {
        this.entityResolver = entityResolver;
    }

    /**
     * Parses an XSD schema file from a specified location and constructs an {@link Xsd} object.
     *
     * @param schemaLocation the location of the XSD schema file, typically a URL or file path.
     * @return the {@link Xsd} object representing the parsed schema.
     * @throws XsdParseException if the schema can't be loaded or is invalid.
     */
    public Xsd parse(String schemaLocation) throws XsdParseException {
        XsdSchemaLoader.Result schema = new XsdSchemaLoader(this::resolve).load(schemaLocation);

        // the namespace prefixes the schema documents declare (the schema component model doesn't know them)
        XsdNamespaceCollector namespaceCollector = new XsdNamespaceCollector();
        for (DocumentReference document : schema.documents()) {
            try {
                namespaceCollector.collect(document.systemId(), resolve(document));
            } catch (IOException | SAXException exception) {
                throw new XsdParseException("Unable to load " + document.systemId(), exception);
            }
        }

        XsdModelBuilder modelBuilder = new XsdModelBuilder(schema.model());
        Map<XmlExpandedName, XsdElementDeclaration> globalElementDeclarations = modelBuilder.build();
        List<String> documentLocations = schema.documents().stream().map(DocumentReference::systemId).distinct().toList();
        return new Xsd(namespaceCollector.getTargetNamespace(), documentLocations,
            namespaceCollector.getNamespaces(), globalElementDeclarations, modelBuilder.getDeclarations(),
            schema.model());
    }

    /**
     * Resolves the location of a schema document with the entity resolver.
     *
     * @param document the reference to the schema document
     * @return the source of the document; its system id is where the document was found
     * @throws IOException  if the location can't be resolved
     * @throws SAXException if the entity resolver fails
     */
    private InputSource resolve(DocumentReference document) throws IOException, SAXException {
        InputSource source = entityResolver instanceof EntityResolver2 entityResolver2
            ? entityResolver2.resolveEntity(null, document.publicId(), document.baseUri(), document.systemId())
            : entityResolver.resolveEntity(document.publicId(), document.systemId());
        if (source == null) {
            throw new IOException("Unable to resolve " + document.systemId());
        }
        // Give both parser passes the same base for references inside this source, even for a stream-only source.
        String sourceId = source.getSystemId();
        String systemId = XMLEntityManager.expandSystemId(
            sourceId != null ? sourceId : document.systemId(), document.baseUri(), false);
        if (Objects.equals(systemId, sourceId)) {
            return source;
        }
        InputSource resolved = new InputSource(systemId);
        resolved.setPublicId(source.getPublicId());
        resolved.setByteStream(source.getByteStream());
        resolved.setCharacterStream(source.getCharacterStream());
        resolved.setEncoding(source.getEncoding());
        return resolved;
    }

}
