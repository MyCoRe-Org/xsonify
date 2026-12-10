package org.mycore.xsonify.xsd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.jdom2.IllegalNameException;
import org.jdom2.Namespace;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xml.XmlQualifiedName;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Collects the namespaces the schema documents declare, by prefix, while streaming through them: no document is kept
 * in memory. Like {@link XmlNamespaces#collect(org.jdom2.Element)}, each element contributes its own namespace first,
 * then its namespace declarations, then the namespaces of its attributes; the default namespaces (see
 * {@link XmlNamespaces#isDefaultNamespace(Namespace)}) are left out, and so are the namespaces JDOM rejects (see
 * {@link org.jdom2.Verifier#checkNamespaceURI(String)}).
 * <p>
 * The documents are read with the JDK's SAX parser ({@link SAXParserFactory#newDefaultInstance()}), not with a JAXP
 * provider found on the class path.
 * </p>
 */
final class XsdNamespaceCollector {

    private final SAXParserFactory parserFactory;

    private final LinkedHashMap<String, LinkedHashSet<Namespace>> namespaces = new LinkedHashMap<>();

    private String targetNamespace;

    XsdNamespaceCollector() {
        this.parserFactory = SAXParserFactory.newDefaultInstance();
        this.parserFactory.setNamespaceAware(true);
    }

    /**
     * Reads a schema document. The first document read is the root document, its target namespace is
     * {@link #getTargetNamespace()}.
     *
     * @param location the location of the document, for error messages
     * @param source   the document
     * @throws XsdParseException if the document can't be read
     */
    void collect(String location, InputSource source) throws XsdParseException {
        // set after the first document, empty if it has none
        boolean rootDocument = targetNamespace == null;
        Handler handler = new Handler();
        try {
            XMLReader reader = parserFactory.newSAXParser().getXMLReader();
            reader.setContentHandler(handler);
            reader.parse(source);
        } catch (IOException | SAXException | ParserConfigurationException exception) {
            throw new XsdParseException("Unable to load " + location, exception);
        }
        if (rootDocument) {
            targetNamespace = handler.rootTargetNamespace != null ? handler.rootTargetNamespace : "";
        }
    }

    /**
     * @return the target namespace of the root document, empty if it has none
     */
    String getTargetNamespace() {
        return targetNamespace;
    }

    /**
     * @return the declared namespaces by prefix (unmodifiable); a prefix can be bound to different namespaces in
     * different documents
     */
    Map<String, Set<Namespace>> getNamespaces() {
        LinkedHashMap<String, Set<Namespace>> copy = new LinkedHashMap<>();
        namespaces.forEach((prefix, prefixNamespaces) -> copy.put(prefix,
            Collections.unmodifiableSet(new LinkedHashSet<>(prefixNamespaces))));
        return Collections.unmodifiableMap(copy);
    }

    private void add(String prefix, String uri) {
        // An empty URI does not contribute a namespace binding.
        if (uri.isEmpty()) {
            return;
        }
        Namespace namespace;
        try {
            namespace = Namespace.getNamespace(prefix, uri);
        } catch (IllegalNameException exception) {
            // Xerces accepts namespace URIs JDOM rejects, such as relative ones starting with a digit, '$' or '-'.
            // No JDOM document can be in such a namespace, so the binding is of no use: leave it out.
            return;
        }
        if (!XmlNamespaces.isDefaultNamespace(namespace)) {
            // same prefix: the set only has to distinguish the URIs, which is what Namespace#equals does
            namespaces.computeIfAbsent(prefix, key -> new LinkedHashSet<>()).add(namespace);
        }
    }

    private final class Handler extends DefaultHandler {

        private final List<String[]> declarations = new ArrayList<>();

        private boolean rootElement = true;

        private String rootTargetNamespace;

        @Override
        public void startPrefixMapping(String prefix, String uri) {
            // reported before startElement, but the element's own namespace comes first
            declarations.add(new String[] { prefix, uri });
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            add(XmlQualifiedName.of(qName).prefix(), uri);
            declarations.forEach(declaration -> add(declaration[0], declaration[1]));
            declarations.clear();
            for (int i = 0; i < attributes.getLength(); i++) {
                add(XmlQualifiedName.of(attributes.getQName(i)).prefix(), attributes.getURI(i));
            }
            if (rootElement) {
                rootTargetNamespace = attributes.getValue("", "targetNamespace");
            }
            rootElement = false;
        }

    }

}
