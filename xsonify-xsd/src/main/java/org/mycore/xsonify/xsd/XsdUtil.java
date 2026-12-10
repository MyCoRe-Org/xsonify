package org.mycore.xsonify.xsd;

import static org.mycore.xsonify.xml.XmlNamespaces.XML_SCHEMA_INSTANCE_URI;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.util.Collections;
import java.util.Enumeration;

import javax.xml.catalog.CatalogFeatures;
import javax.xml.catalog.CatalogManager;
import javax.xml.catalog.CatalogResolver;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.xml.sax.EntityResolver;
import org.xml.sax.InputSource;

/**
 * Utility class for XSD-related operations.
 * Includes methods for determining the schema location of an XML document,
 * creating a catalog resolver, and parsing an XSD.
 */
public final class XsdUtil {

    private XsdUtil() {
    }

    /**
     * Determines the location of the associated XSD schema for a given XML document.
     *
     * <p>This method retrieves the XSD schema location from the XML document's root element.
     * It looks for the location through the following prioritized methods:</p>
     * <ol>
     *   <li>Checks for the {@code xsi:schemaLocation} attribute, which typically contains a namespace URI and the schema location separated by a space.</li>
     *   <li>If not found, checks for the {@code xsi:noNamespaceSchemaLocation} attribute, which directly specifies the schema location.</li>
     *   <li>If neither are found, it consults the namespace URI of the root element.</li>
     * </ol>
     *
     * <h4>Example:</h4>
     * <p>For the following XML document:</p>
     * <pre>
     * {@code
     * <root xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
     *       xsi:schemaLocation="http://www.example.com example.xsd">
     * </root>
     * }
     * </pre>
     * <p>The method will return {@code "example.xsd"}.</p>
     *
     * @param document The XML document whose associated XSD schema location needs to be determined.
     * @return The XSD schema location as a URI string if found; otherwise returns {@code null}.
     */
    public static String getXsdSchemaLocation(Document document) {
        Element root = document.getRootElement();
        Namespace xsi = Namespace.getNamespace(XML_SCHEMA_INSTANCE_URI);

        // schemaLocation
        String schemaLocation = root.getAttributeValue("schemaLocation", xsi);
        if (schemaLocation != null) {
            String[] split = schemaLocation.split(" ");
            return split.length == 2 ? split[1] : split[0];
        }

        // noNamespaceSchemaLocation
        String noNamespaceSchemaLocation = root.getAttributeValue("noNamespaceSchemaLocation", xsi);
        if (noNamespaceSchemaLocation != null) {
            return noNamespaceSchemaLocation;
        }

        // namespace based on root
        if (!root.getNamespaceURI().isEmpty()) {
            return root.getNamespaceURI();
        }

        return null;
    }

    /**
     * Creates a catalog resolver using the given resource name.
     *
     * @param resourceName The name of the resource to use for the catalog. Usually this is 'catalog.xml'.
     * @return A CatalogResolver instance.
     * @throws IOException If an I/O error occurs.
     */
    public static CatalogResolver createCatalogResolver(String resourceName) throws IOException {
        Enumeration<URL> systemResources = ClassLoader.getSystemResources(resourceName);
        URI[] catalogURIs = Collections.list(systemResources).stream()
            .map(URL::toString)
            .distinct()
            .map(URI::create)
            .toArray(URI[]::new);
        return CatalogManager.catalogResolver(CatalogFeatures.defaults(), catalogURIs);
    }

    /**
     * Parses an XSD from a given schema location, resolved with the 'catalog.xml' on the class path.
     *
     * @param schemaLocation The location of the XSD schema.
     * @return A Xsd object representing the parsed XSD.
     * @throws IOException       If an I/O error occurs while reading the 'catalog.xml'.
     * @throws XsdParseException If an xsd parse error occur.
     */
    public static Xsd getXsdFromCatalog(String schemaLocation) throws IOException, XsdParseException {
        CatalogResolver catalogResolver = XsdUtil.createCatalogResolver("catalog.xml");
        return getXsdFromCatalog(schemaLocation, catalogResolver);
    }

    /**
     * Parses an XSD from a given schema location using a specified catalog resolver.
     *
     * @param schemaLocation  The location of the XSD schema.
     * @param catalogResolver The CatalogResolver to use for resolving catalogs.
     * @return A Xsd object representing the parsed XSD.
     * @throws XsdParseException If an xsd parse error occur.
     */
    public static Xsd getXsdFromCatalog(String schemaLocation, CatalogResolver catalogResolver)
        throws XsdParseException {
        return new XsdParser(catalogResolver).parse(schemaLocation);
    }

    /**
     * Parses an XSD whose schema documents are system resources (see {@link ClassLoader#getSystemResource(String)}).
     *
     * @param systemResource the name of the system resource of the root schema document
     * @return A Xsd object representing the parsed XSD.
     * @throws XsdParseException If an xsd parse error occur.
     */
    public static Xsd getXsdFromResource(String systemResource) throws XsdParseException {
        return new XsdParser(systemResourceResolver()).parse(systemResource);
    }

    /**
     * @return an entity resolver which resolves system ids to system resources (see
     * {@link ClassLoader#getSystemResource(String)}), null if there is no such resource
     */
    public static EntityResolver systemResourceResolver() {
        return (publicId, systemId) -> {
            URL url = ClassLoader.getSystemResource(systemId);
            return url != null ? new InputSource(url.toString()) : null;
        };
    }

}
