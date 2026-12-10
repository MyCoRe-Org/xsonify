package org.mycore.xsonify.xsd;

import java.io.IOException;
import java.net.URL;

import javax.xml.catalog.CatalogResolver;

import org.jdom2.Document;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;

public abstract class XsdBaseTest {

    public Document getXml(String resourceName) throws JDOMException, IOException {
        URL resource = XsdBaseTest.class.getResource(resourceName);
        if (resource == null) {
            throw new IllegalArgumentException("Unable to locate resource '" + resourceName + "'.");
        }
        return new SAXBuilder().build(resource);
    }

    public Xsd getXsd(String schemaLocation) throws IOException, XsdParseException {
        CatalogResolver catalogResolver = XsdUtil.createCatalogResolver("catalog.xml");
        return new XsdParser(catalogResolver).parse(schemaLocation);
    }

}
