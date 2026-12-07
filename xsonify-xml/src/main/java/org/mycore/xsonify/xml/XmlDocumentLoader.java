package org.mycore.xsonify.xml;

import java.io.IOException;
import java.io.StringReader;

import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

public interface XmlDocumentLoader {

    XmlDocument load(String systemId) throws IOException, SAXException, XmlParseException;

    /**
     * Returns the source of a document without parsing it, for another XML processor. The system id of the source is
     * where the document was found, so that the processor can recognize a document it already read.
     * <p>
     * The default implementation loads the document and serializes it again; implementations which know where the
     * document is located should override it.
     * </p>
     *
     * @param systemId the system identifier of the document
     * @return the source of the document
     */
    default InputSource loadSource(String systemId) throws IOException, SAXException, XmlParseException {
        InputSource source = new InputSource(new StringReader(load(systemId).toXml(false)));
        source.setSystemId(systemId);
        return source;
    }

}
