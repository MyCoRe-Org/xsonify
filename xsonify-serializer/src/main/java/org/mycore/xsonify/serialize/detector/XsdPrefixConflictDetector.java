package org.mycore.xsonify.serialize.detector;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.mycore.xsonify.xml.XmlBuiltInAttributes;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdAmbiguousNodeException;
import org.mycore.xsonify.xsd.XsdAnyException;
import org.mycore.xsonify.xsd.XsdNoSuchNodeException;
import org.mycore.xsonify.xsd.node.XsdAttribute;
import org.mycore.xsonify.xsd.node.XsdElement;
import org.mycore.xsonify.xsd.node.XsdNode;

/**
 * Detects potential naming conflicts in XML schemas based on the prefix of XML elements and attributes.
 * <p>
 * The detector identifies nodes within the XML schema that have children or attributes with the same name
 * (ignoring the namespace prefix). Such conflicts can lead to issues during serialization or deserialization
 * when namespace prefixes are omitted or changed.
 * </p>
 */
public class XsdPrefixConflictDetector implements XsdDetector<Boolean> {

    private final Xsd xsd;

    private final Map<XsdNode, Map<String, Set<XmlExpandedName>>> elementNameConflicts;

    private final Map<XsdNode, Map<String, Set<XmlExpandedName>>> attributeNameConflicts;

    /**
     * Constructs a new {@code XsdPrefixConflictDetector} instance for the given XSD.
     *
     * @param xsd The XML schema to analyze for naming conflicts.
     */
    public XsdPrefixConflictDetector(Xsd xsd) {
        this.xsd = xsd;
        this.elementNameConflicts = new HashMap<>();
        this.attributeNameConflicts = new HashMap<>();

        Collection<XsdElement> elementCollection = xsd.collect(XsdElement.class);

        for (XsdElement xsdElement : elementCollection) {
            // elements
            List<XsdElement> elementNodes = XsdElement.resolveReferences(xsdElement.collectElements());
            Map<String, Set<XmlExpandedName>> duplicateElements = getDuplicates(elementNodes.stream()
                .map(XsdNode::getName).toList());
            if (!duplicateElements.isEmpty()) {
                this.elementNameConflicts.put(xsdElement, duplicateElements);
            }
            // attributes
            // as they appear in a document: unqualified local attributes have no namespace
            List<XmlExpandedName> attributeNames = XsdAttribute.resolveReferences(xsdElement.collectAttributes())
                .stream().map(XsdAttribute::getDocumentName).toList();
            Map<String, Set<XmlExpandedName>> duplicateAttributes = getDuplicates(attributeNames);
            if (!duplicateAttributes.isEmpty()) {
                this.attributeNameConflicts.put(xsdElement, duplicateAttributes);
            }
        }
    }

    /**
     * Retrieves the local names (if any) which occur with more than one namespace.
     *
     * @param names The names to check.
     * @return A map containing duplicated names as keys and their corresponding XML expanded names as values.
     */
    private Map<String, Set<XmlExpandedName>> getDuplicates(List<XmlExpandedName> names) {
        Map<String, Set<XmlExpandedName>> nameMap = new HashMap<>();
        names.forEach(name -> nameMap.computeIfAbsent(name.local(), local -> new HashSet<>()).add(name));
        return nameMap.entrySet().stream()
            .filter(entry -> entry.getValue().size() > 1)
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Retrieves the detected element naming conflicts.
     *
     * @return A map where the key is an XML node, and the value is another map
     * containing the conflicting names as keys and their corresponding XML expanded names as values.
     */
    public Map<XsdNode, Map<String, Set<XmlExpandedName>>> getElementNameConflicts() {
        return elementNameConflicts;
    }

    /**
     * Retrieves the detected attribute naming conflicts.
     *
     * @return A map where the key is an XML node, and the value is another map
     * containing the conflicting names as keys and their corresponding XML expanded names as values.
     */
    public Map<XsdNode, Map<String, Set<XmlExpandedName>>> getAttributeNameConflicts() {
        return attributeNameConflicts;
    }

    @Override
    public Boolean detect(XmlPath path) throws XsdDetectorException {
        XmlPath.Node lastNode = path.last();
        if (XmlPath.Type.ELEMENT.equals(lastNode.type())) {
            return checkElement(path);
        }
        return checkAttribute(path);
    }

    private boolean checkElement(XmlPath path) throws XsdDetectorException {
        try {
            return check(path, this.elementNameConflicts);
        } catch (XsdNoSuchNodeException | XsdAmbiguousNodeException xsdException) {
            throw new XsdDetectorException("Unable to serialize path: " + path, xsdException);
        } catch (XsdAnyException anyException) {
            return true;
        }
    }

    private boolean checkAttribute(XmlPath path) throws XsdDetectorException {
        try {
            return check(path, this.attributeNameConflicts);
        } catch (XsdNoSuchNodeException | XsdAmbiguousNodeException xsdException) {
            XmlPath.Node attributeNode = path.last();
            if (XmlBuiltInAttributes.is(attributeNode.name().expandedName())) {
                return true;
            }
            throw new XsdDetectorException("Unable to serialize path: " + path, xsdException);
        } catch (XsdAnyException anyException) {
            return true;
        }
    }

    private boolean check(XmlPath path, Map<XsdNode, Map<String, Set<XmlExpandedName>>> nameConflicts)
        throws XsdAnyException, XsdNoSuchNodeException, XsdAmbiguousNodeException {
        List<? extends XsdNode> nodes = xsd.resolvePath(path);
        XsdNode nodeToCheck = nodes.getLast();
        if (nodes.size() == 1) {
            return false;
        }
        XsdNode parent = nodes.get(nodes.size() - 2);
        return hasConflict(nameConflicts, parent, nodeToCheck);
    }

    /**
     * Checks if a child element declaration shares its local name with another element of its parent, both already
     * resolved, for example by {@link Xsd#resolveChildElement}.
     *
     * @param parent  the declaration of the parent element
     * @param element the declaration of the child element
     * @return true if the prefix of the child element is required to tell it apart
     */
    public boolean hasElementConflict(XsdElement parent, XsdElement element) {
        return hasConflict(this.elementNameConflicts, parent, element);
    }

    /**
     * Checks if an attribute declaration shares its local name with another attribute of its element, both already
     * resolved, for example by {@link Xsd#resolveAttribute}.
     *
     * @param element   the declaration of the element
     * @param attribute the declaration of the attribute
     * @return true if the prefix of the attribute is required to tell it apart
     */
    public boolean hasAttributeConflict(XsdElement element, XsdAttribute attribute) {
        return hasConflict(this.attributeNameConflicts, element, attribute);
    }

    private static boolean hasConflict(Map<XsdNode, Map<String, Set<XmlExpandedName>>> nameConflicts,
        XsdNode parent, XsdNode node) {
        Map<String, Set<XmlExpandedName>> conflicts = nameConflicts.get(parent);
        if (conflicts == null) {
            return false;
        }
        return conflicts.containsKey(node.getName().local());
    }

}
