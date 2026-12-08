package org.mycore.xsonify.xml;

import java.util.HashMap;
import java.util.Map;
import java.util.Stack;

import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * <p>Custom SAX handler for building an XML document using the provided API.</p>
 * <p>Features currently not supported by this XmlSaxBuilder include:</p>
 * <ul>
 *   <li>Processing instructions: This implementation does not currently handle XML processing instructions.</li>
 *   <li>DTDs (Document Type Definitions): The DOCTYPE is not kept in the document, and the document is not validated
 *   against the DTD. The SAX parser reads the DTD though, so the entities it declares are expanded.</li>
 *   <li>XML entities: Entity references are expanded by the SAX parser; the document keeps only their text.</li>
 *   <li>CDATA sections: Currently, this parser does not distinguish CDATA sections and treats them as regular text nodes.</li>
 *   <li>XML comments: This implementation does not capture or preserve comments from the XML document.</li>
 * </ul>
 */
public class XmlSaxBuilder extends DefaultHandler {

    protected final Stack<XmlElement> elementStack;

    protected XmlDocument xmlDocument;

    protected final Map<String, XmlNamespace> prefixToNamespaceMap;

    protected final Map<String, XmlNamespace> inheritedNamespaces;

    // SAX may report a text in several chunks: collected until the next element starts or ends
    private final StringBuilder pendingText = new StringBuilder();

    /**
     * Constructs a new {@code XmlSaxBuilder}.
     */
    public XmlSaxBuilder() {
        this.elementStack = new Stack<>();
        this.prefixToNamespaceMap = new HashMap<>();
        this.inheritedNamespaces = new HashMap<>();
    }

    /**
     * Returns the {@link XmlDocument} that has been built by this SAX builder.
     *
     * @return the constructed XML document
     */
    public XmlDocument getDocument() {
        return xmlDocument;
    }

    /**
     * Invoked at the start of document parsing.
     * Initializes a new {@link XmlDocument} instance.
     *
     * @throws SAXException if a SAX error occurs during the start of document parsing
     */
    @Override
    public void startDocument() throws SAXException {
        xmlDocument = new XmlDocument();
    }

    /**
     * Called at the start of an XML element.
     * <p>
     * This method creates a new {@link XmlElement} with the appropriate namespace,
     * adds any namespace declarations and attributes, and attaches the element to its parent or the document root.
     *
     * @param uri the Namespace URI, or the empty string if the element has no Namespace URI or if Namespace processing is not being performed
     * @param localName the local name (without prefix), or the empty string if Namespace processing is not being performed
     * @param qName the qualified name (with prefix), or the empty string if qualified names are not available
     * @param attributes the attributes attached to the element. If there are no attributes, it shall be an empty Attributes object
     * @throws SAXException if a SAX error occurs during element processing
     */
    @Override
    public void startElement(String uri, String localName, String qName, Attributes attributes) throws SAXException {
        flushText();
        String prefix = qName.contains(":") ? qName.split(":")[0] : "";
        XmlNamespace elementNamespace = getElementNamespace(prefix);

        // Create Element
        XmlElement xmlElement;
        if (elementStack.isEmpty()) {
            xmlElement = new XmlElement(localName, elementNamespace, xmlDocument);
            xmlDocument.setRoot(xmlElement);
        } else {
            XmlElement parentElement = elementStack.peek();
            xmlElement = new XmlElement(localName, elementNamespace, parentElement.getDocument());
            parentElement.add(xmlElement);
        }

        // Add namespaces to the element if they are not already inherited from its parent
        for (XmlNamespace additionalNamespace : prefixToNamespaceMap.values()) {
            if (inheritedNamespaces.containsKey(additionalNamespace.prefix())) {
                continue;
            }
            if (!elementNamespace.equals(additionalNamespace)) {
                xmlElement.setAdditionalNamespace(additionalNamespace);
            }
            inheritedNamespaces.put(additionalNamespace.prefix(), additionalNamespace);
        }

        // Handle attributes
        for (int i = 0; i < attributes.getLength(); i++) {
            String attrQName = attributes.getQName(i);
            String attrValue = attributes.getValue(i);
            String attrLocalName = attributes.getLocalName(i);
            String attrPrefix = attrQName.contains(":") ? attrQName.split(":")[0] : "";
            XmlAttribute xmlAttribute = new XmlAttribute(attrLocalName, attrValue, getAttributeNamespace(attrPrefix));
            xmlElement.setAttribute(xmlAttribute);
        }

        // Push the new element onto the stack
        elementStack.push(xmlElement);
    }

    private XmlNamespace getElementNamespace(String prefix) {
        if (XmlNamespace.XML.prefix().equals(prefix)) {
            return XmlNamespace.XML;
        }
        return prefixToNamespaceMap.getOrDefault(prefix, XmlNamespace.EMPTY);
    }

    private XmlNamespace getAttributeNamespace(String prefix) {
        if (XmlNamespace.XML.prefix().equals(prefix)) {
            return XmlNamespace.XML;
        }
        if (XmlNamespace.EMPTY.prefix().equals(prefix)) {
            return XmlNamespace.EMPTY;
        }
        return prefixToNamespaceMap.getOrDefault(prefix, XmlNamespace.EMPTY);
    }

    /**
     * Invoked at the end of an XML element.
     * <p>
     * This method removes the current element from the internal element stack.
     *
     * @param uri the Namespace URI, or the empty string if the element has no Namespace URI or if Namespace processing is not being performed
     * @param localName the local name (without prefix), or the empty string if Namespace processing is not being performed
     * @param qName the qualified name (with prefix), or the empty string if qualified names are not available
     * @throws SAXException if a SAX error occurs during element processing
     */
    @Override
    public void endElement(String uri, String localName, String qName) throws SAXException {
        flushText();
        elementStack.pop();
    }

    @Override
    public void startPrefixMapping(String prefix, String uri) throws SAXException {
        prefixToNamespaceMap.put(prefix, new XmlNamespace(prefix, uri));
    }

    @Override
    public void endPrefixMapping(String prefix) throws SAXException {
        prefixToNamespaceMap.remove(prefix);
        inheritedNamespaces.remove(prefix);
    }

    @Override
    public void characters(char[] ch, int start, int length) {
        if (!elementStack.isEmpty()) {
            pendingText.append(ch, start, length);
        }
    }

    /**
     * Adds the text collected since the last element start or end to the current element. Text which consists only of
     * whitespace or control characters ({@link String#trim()}) is dropped, except a single space. The decision is made
     * for the whole text, not for every chunk SAX reports, so the result doesn't depend on how the SAX parser splits
     * the text (e.g. at character references like {@code &#10;}).
     */
    private void flushText() {
        if (pendingText.isEmpty()) {
            return;
        }
        String text = pendingText.toString();
        pendingText.setLength(0);
        if (text.trim().isEmpty() && !text.equals(" ")) {
            return;
        }
        XmlElement parentElement = elementStack.peek();
        XmlContent lastContent = getLast(parentElement);
        if (!(lastContent instanceof XmlText lastText)) {
            XmlText xmlText = new XmlText(text);
            parentElement.addText(xmlText);
        } else {
            lastText.append(text);
        }
    }

    private XmlContent getLast(XmlElement element) {
        if (element.getContent().isEmpty()) {
            return null;
        }
        return element.getContent().getLast();
    }

}
