package org.mycore.xsonify.serialize.detector;

import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAmbiguousNodeException;
import org.mycore.xsonify.xsd.XsdAnyException;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdNoSuchNodeException;

/**
 * Detects if an element can occur more than once in its parent, according to the content model of the parent: the
 * element's particle or an enclosing particle (sequence, choice, group) has a {@code maxOccurs} greater than one, or
 * the content model contains the element more than once.
 */
public class XsdRepeatableElementDetector implements XsdDetector<Boolean> {

    private final Xsd xsd;

    /**
     * Constructs a new detector for the given XSD.
     *
     * @param xsd the XSD
     */
    public XsdRepeatableElementDetector(Xsd xsd) {
        this.xsd = xsd;
    }

    /**
     * Checks if a child element is repeatable in its parent, which is already resolved.
     *
     * @param parent    the declaration of the parent element
     * @param childName the name of the child element
     * @return true if the child can occur more than once; false if the parent doesn't declare such a child, e.g.
     * because it is content of {@code xs:any}
     */
    public boolean isRepeatable(XsdElementDeclaration parent, XmlExpandedName childName) {
        return parent.isRepeatable(childName);
    }

    /**
     * Determines if the specified XML path refers to a repeatable element in the XSD. The root element and elements
     * the schema doesn't know (e.g. content of {@code xs:any}) are not repeatable.
     *
     * @param path The XML path to be checked.
     * @return {@code true} if the element at the given XML path is repeatable, {@code false} otherwise.
     * @throws XsdDetectorException if the root element is not found in the XSD definition.
     */
    @Override
    public Boolean detect(XmlPath path) throws XsdDetectorException {
        if (path.size() <= 1) {
            return false;
        }
        XsdElementDeclaration parent;
        try {
            parent = xsd.resolveRootDeclaration(path.root().name());
        } catch (XsdNoSuchNodeException noSuchNodeException) {
            throw new XsdDetectorException("Unable to find element " + path.root().name() + " in xsd definition.",
                noSuchNodeException);
        }
        try {
            for (int i = 1; i < path.size() - 1; i++) {
                parent = xsd.resolveChildDeclaration(parent, path.at(i).name());
            }
        } catch (XsdAnyException | XsdNoSuchNodeException | XsdAmbiguousNodeException unknownParent) {
            return false;
        }
        return isRepeatable(parent, path.last().name().expandedName());
    }

}
