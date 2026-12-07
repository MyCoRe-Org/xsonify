package org.mycore.xsonify.serialize.detector;

import java.util.List;

import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAmbiguousNodeException;
import org.mycore.xsonify.xsd.XsdAnyException;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdNoSuchNodeException;

/**
 * The {@code XsdMixedContentDetector} class is designed to detect mixed content elements
 * within an XML Schema Definition (XSD). In XML Schema, an element with mixed content
 * can contain both child elements and character data. This detector identifies such
 * elements and provides utility methods to query this information.
 */
public class XsdMixedContentDetector implements XsdDetector<Boolean> {

    private final Xsd xsd;

    /**
     * Constructs an {@code XsdMixedContentDetector} for the provided XSD.
     *
     * @param xsd the XML Schema Definition to analyze
     */
    public XsdMixedContentDetector(Xsd xsd) {
        this.xsd = xsd;
    }

    /**
     * Returns the element declarations with mixed content.
     *
     * @return the element declarations which have mixed content
     */
    public List<XsdElementDeclaration> getMixedContentElements() {
        return xsd.getElementDeclarations().stream()
            .filter(XsdElementDeclaration::isMixed)
            .toList();
    }

    /**
     * Checks if an element declaration which is already resolved, for example by {@link Xsd#resolveChildDeclaration},
     * has mixed content.
     * <p>
     * Unlike {@link #detect(XmlPath)}, this doesn't check the ancestors of the element. A serializer which handles
     * the content of a mixed element itself never asks for the descendants, so there is no difference.
     * </p>
     *
     * @param declaration the element declaration
     * @return true if the element has mixed content
     */
    public boolean isMixed(XsdElementDeclaration declaration) {
        return declaration.isMixed();
    }

    /**
     * Determines if the provided XML path is in mixed content: the element or one of its ancestors has mixed
     * content.
     *
     * @param path the XML path to check
     * @return {@code true} if the path is in mixed content, otherwise {@code false}
     */
    @Override
    public Boolean detect(XmlPath path) throws XsdDetectorException {
        if (path.last() == null) {
            return false;
        }
        try {
            return xsd.resolveDeclarationPath(path).stream().anyMatch(XsdElementDeclaration::isMixed);
        } catch (XsdAnyException anyException) {
            return false;
        } catch (XsdNoSuchNodeException | XsdAmbiguousNodeException xsdException) {
            throw new XsdDetectorException("Unable to detect mixed content for '" + path + "'.", xsdException);
        }
    }

}
