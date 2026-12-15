package org.mycore.xsonify.serialize;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.xml.catalog.CatalogFeatures;
import javax.xml.catalog.CatalogManager;
import javax.xml.catalog.CatalogResolver;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

import org.jdom2.Document;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.Assertions;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.w3c.dom.ls.DOMImplementationLS;
import org.w3c.dom.ls.LSInput;
import org.w3c.dom.ls.LSResourceResolver;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.Error;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

/**
 * Serializes XML to JSON like {@link Xml2JsonSerializer} and checks the JSON against the JSON Schema
 * {@link JsonSchemaGenerator} generates with the same settings. Only JSON of documents which are valid against the
 * XML schema is checked: xml2json writes what it can for invalid documents, which the JSON Schema doesn't describe.
 */
public final class JsonSchemaCheck {

    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);

    private static final Map<Xsd, Schema> XML_SCHEMAS = Collections.synchronizedMap(new IdentityHashMap<>());

    /**
     * The root elements and reasons of the documents which weren't checked because they are invalid.
     */
    private static final Set<String> SKIPPED = Collections.synchronizedSet(new TreeSet<>());

    private JsonSchemaCheck() {
    }

    public static ObjectNode xml2json(Xsd xsd, Document document) throws SerializationException {
        return xml2json(xsd, new SerializerSettings(), document);
    }

    public static ObjectNode xml2json(Xsd xsd, SerializerSettings settings, Document document)
        throws SerializationException {
        return xml2json(xsd, settings, new SerializerStyle(), document);
    }

    public static ObjectNode xml2json(Xsd xsd, SerializerSettings settings, SerializerStyle style, Document document)
        throws SerializationException {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings, style).serialize(document);
        check(xsd, settings, style, document, json);
        return json;
    }

    /**
     * Checks the JSON of a document against the generated JSON Schema, if the document is valid.
     */
    public static void check(Xsd xsd, SerializerSettings settings, Document document, ObjectNode json) {
        check(xsd, settings, new SerializerStyle(), document, json);
    }

    /**
     * Checks the JSON of a document against the JSON Schema generated with a style, if the document is valid.
     */
    public static void check(Xsd xsd, SerializerSettings settings, SerializerStyle style, Document document,
        ObjectNode json) {
        String invalid = validateXml(xsd, document);
        if (invalid != null) {
            if (SKIPPED.add(document.getRootElement().getQualifiedName() + ": " + invalid)) {
                System.out.println("JSON Schema check skipped, invalid document: "
                    + document.getRootElement().getQualifiedName() + ": " + invalid);
            }
            return;
        }
        XmlExpandedName rootName = XmlExpandedName.of(document.getRootElement());
        ObjectNode schema = new JsonSchemaGenerator(xsd, settings, style).generate(rootName);
        List<Error> errors = REGISTRY.getSchema(schema).validate(json);
        if (!errors.isEmpty()) {
            StringBuilder message
                = new StringBuilder("JSON doesn't match the JSON Schema for " + settings + ", " + style);
            errors.forEach(error -> message.append("\n  ").append(error));
            message.append("\njson: ").append(json.toPrettyString());
            Assertions.fail(message.toString());
        }
    }

    /**
     * Validates JSON against a JSON Schema.
     *
     * @return the errors, empty if the JSON is valid
     */
    public static List<Error> validate(ObjectNode schema, ObjectNode json) {
        return REGISTRY.getSchema(schema).validate(json);
    }

    /**
     * @return true if the document is valid against the schema
     */
    public static boolean isValid(Xsd xsd, Document document) {
        return validateXml(xsd, document) == null;
    }

    /**
     * @return null if the document is valid, otherwise why it isn't
     */
    private static String validateXml(Xsd xsd, Document document) {
        try {
            String xml = new XMLOutputter().outputString(document);
            xmlSchema(xsd).newValidator().validate(new StreamSource(new StringReader(xml)));
            return null;
        } catch (SAXException invalid) {
            return invalid.getMessage();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Schema xmlSchema(Xsd xsd) {
        return XML_SCHEMAS.computeIfAbsent(xsd, key -> {
            try {
                SchemaFactory factory = SchemaFactory.newDefaultInstance();
                // like XsdParser: MyCoRe's schemas violate unique particle attribution
                factory.setFeature("http://apache.org/xml/features/validation/schema-full-checking", false);
                LSResourceResolver resolver = resolver();
                factory.setResourceResolver(resolver);
                String location = xsd.getDocumentLocations().getFirst();
                return factory.newSchema(new StreamSource(resolve(location)));
            } catch (SAXException | IOException exception) {
                throw new IllegalStateException("Unable to load the schema for validation", exception);
            }
        });
    }

    private static CatalogResolver catalog() throws IOException {
        Enumeration<URL> catalogs = ClassLoader.getSystemResources("catalog.xml");
        URI[] uris = Collections.list(catalogs).stream().map(URL::toString).distinct().map(URI::create)
            .toArray(URI[]::new);
        CatalogFeatures features = CatalogFeatures.builder().with(CatalogFeatures.Feature.RESOLVE, "continue").build();
        return CatalogManager.catalogResolver(features, uris);
    }

    /**
     * Resolves a schema location like the tests load schemas: by catalog, otherwise as system resource.
     */
    private static String resolve(String location) throws IOException {
        InputSource source = catalog().resolveEntity(null, location);
        if (source != null && source.getSystemId() != null) {
            return source.getSystemId();
        }
        URL resource = ClassLoader.getSystemResource(location);
        return resource != null ? resource.toString() : location;
    }

    private static LSResourceResolver resolver() throws IOException {
        CatalogResolver catalog = catalog();
        DOMImplementationLS ls;
        try {
            ls = (DOMImplementationLS) DocumentBuilderFactory.newDefaultInstance().newDocumentBuilder()
                .getDOMImplementation();
        } catch (ParserConfigurationException exception) {
            throw new IllegalStateException(exception);
        }
        return (type, namespaceURI, publicId, systemId, baseURI) -> {
            if (systemId == null) {
                return null;
            }
            LSInput input = catalog.resolveResource(type, namespaceURI, publicId, systemId, baseURI);
            if (input != null && input.getSystemId() != null) {
                return input;
            }
            // like XsdUtil.systemResourceResolver(), otherwise relative to the including document
            URL resource = ClassLoader.getSystemResource(systemId);
            if (resource == null) {
                return null;
            }
            LSInput resourceInput = ls.createLSInput();
            resourceInput.setSystemId(resource.toString());
            return resourceInput;
        };
    }

}
