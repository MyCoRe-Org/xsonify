package org.mycore.xsonify.serialize.detector;

import java.io.IOException;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

import org.jdom2.Document;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.mycore.xsonify.xml.XmlException;
import org.mycore.xsonify.xsd.Xsd;

public abstract class XsdDetectorTest {

    protected Document getXmlDocument(String resource) throws IOException, JDOMException {
        URL xmlResource = XsdDetectorTest.class.getResource(resource);
        return new SAXBuilder().build(xmlResource);
    }

    public Map<String, Namespace> getNamespaces(Xsd xsd) throws XmlException {
        LinkedHashMap<String, LinkedHashSet<Namespace>> collectedNamespaces = xsd.collectNamespaces();
        LinkedHashMap<String, Namespace> namespaces = new LinkedHashMap<>();
        for (Map.Entry<String, LinkedHashSet<Namespace>> entry : collectedNamespaces.entrySet()) {
            String prefix = entry.getKey();
            LinkedHashSet<Namespace> namespaceSet = entry.getValue();
            if (namespaceSet.isEmpty()) {
                throw new XmlException("Empty namespace set for prefix '" + prefix + "'.");
            }
            namespaces.put(prefix, namespaceSet.stream().findFirst().get());
        }
        return namespaces;
    }

}
