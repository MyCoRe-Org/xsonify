package org.mycore.xsonify.xml;

import org.jdom2.Document;
import org.jdom2.Element;

/**
 * A strategy interface to apply XML namespace declarations to an XML document.
 */
public interface XmlNamespaceDeclarationStrategy {

    /**
     * Applies the namespace declaration strategy to the entire XML document.
     *
     * @param document the XML document to apply the strategy to
     * @throws XmlException if the strategy can't be applied
     */
    default void apply(Document document) throws XmlException {
        apply(document.getRootElement());
    }

    /**
     * Applies the namespace declaration strategy to a specific XML element.
     *
     * @param element the XML element to which the strategy should be applied
     * @throws XmlException if the strategy can't be applied
     */
    void apply(Element element) throws XmlException;

}
