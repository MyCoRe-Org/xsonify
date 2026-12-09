package org.mycore.xsonify.serialize.detector;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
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
import org.mycore.xsonify.xsd.XsdAttributeDeclaration;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdNoSuchNodeException;

/**
 * Detects potential naming conflicts in XML schemas based on the prefix of XML elements and attributes.
 * <p>
 * The detector identifies element declarations which have child elements or attributes with the same local name
 * in different namespaces. Such conflicts can lead to issues during serialization or deserialization when namespace
 * prefixes are omitted or changed.
 * </p>
 */
public class XsdPrefixConflictDetector implements XsdDetector<Boolean> {

    private final Xsd xsd;

    private final Map<XsdElementDeclaration, Map<String, Set<XmlExpandedName>>> elementNameConflicts;

    private final Map<XsdElementDeclaration, Map<String, Set<XmlExpandedName>>> attributeNameConflicts;

    /**
     * Constructs a new {@code XsdPrefixConflictDetector} instance for the given XSD.
     *
     * @param xsd The XML schema to analyze for naming conflicts.
     */
    public XsdPrefixConflictDetector(Xsd xsd) {
        this.xsd = xsd;
        this.elementNameConflicts = new HashMap<>();
        this.attributeNameConflicts = new HashMap<>();
        for (XsdElementDeclaration declaration : xsd.getElementDeclarations()) {
            Map<String, Set<XmlExpandedName>> duplicateElements = getDuplicates(declaration.getChildElements()
                .stream().map(XsdElementDeclaration::getName).toList());
            if (!duplicateElements.isEmpty()) {
                this.elementNameConflicts.put(declaration, duplicateElements);
            }
            Map<String, Set<XmlExpandedName>> duplicateAttributes = getDuplicates(declaration.getAttributes()
                .stream().map(XsdAttributeDeclaration::getName).toList());
            if (!duplicateAttributes.isEmpty()) {
                this.attributeNameConflicts.put(declaration, duplicateAttributes);
            }
        }
    }

    /**
     * Returns the local names which occur with more than one namespace.
     *
     * @param names the names to check
     * @return the conflicting local names and their expanded names
     */
    private static Map<String, Set<XmlExpandedName>> getDuplicates(Collection<XmlExpandedName> names) {
        return names.stream()
            .collect(Collectors.groupingBy(XmlExpandedName::local, Collectors.toCollection(LinkedHashSet::new)))
            .entrySet().stream()
            .filter(entry -> entry.getValue().size() > 1)
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Retrieves the detected element naming conflicts.
     *
     * @return A map where the key is an element declaration, and the value is another map
     * containing the conflicting names of its child elements as keys and their expanded names as values.
     */
    public Map<XsdElementDeclaration, Map<String, Set<XmlExpandedName>>> getElementNameConflicts() {
        return elementNameConflicts;
    }

    /**
     * Retrieves the detected attribute naming conflicts.
     *
     * @return A map where the key is an element declaration, and the value is another map
     * containing the conflicting names of its attributes as keys and their expanded names as values.
     */
    public Map<XsdElementDeclaration, Map<String, Set<XmlExpandedName>>> getAttributeNameConflicts() {
        return attributeNameConflicts;
    }

    @Override
    public Boolean detect(XmlPath path) throws XsdDetectorException {
        XmlPath.Node lastNode = path.last();
        try {
            List<XsdElementDeclaration> declarations = xsd.resolveDeclarationPath(path);
            XsdElementDeclaration element = declarations.getLast();
            if (lastNode.isAttribute()) {
                return hasAttributeConflict(element, xsd.resolveAttributeDeclaration(element, lastNode.name()));
            }
            return declarations.size() > 1 && hasElementConflict(declarations.get(declarations.size() - 2), element);
        } catch (XsdAnyException anyException) {
            return true;
        } catch (XsdNoSuchNodeException | XsdAmbiguousNodeException xsdException) {
            if (lastNode.isAttribute() && XmlBuiltInAttributes.is(lastNode.name().expandedName())) {
                return true;
            }
            throw new XsdDetectorException("Unable to serialize path: " + path, xsdException);
        }
    }

    /**
     * Checks if a child element declaration shares its local name with another element of its parent, both already
     * resolved, for example by {@link Xsd#resolveChildDeclaration}.
     *
     * @param parent  the declaration of the parent element
     * @param element the declaration of the child element
     * @return true if the prefix of the child element is required to tell it apart
     */
    public boolean hasElementConflict(XsdElementDeclaration parent, XsdElementDeclaration element) {
        return hasConflict(this.elementNameConflicts, parent, element.getName());
    }

    /**
     * Checks if an attribute declaration shares its local name with another attribute of its element, both already
     * resolved, for example by {@link Xsd#resolveAttributeDeclaration}.
     *
     * @param element   the declaration of the element
     * @param attribute the declaration of the attribute
     * @return true if the prefix of the attribute is required to tell it apart
     */
    public boolean hasAttributeConflict(XsdElementDeclaration element, XsdAttributeDeclaration attribute) {
        return hasConflict(this.attributeNameConflicts, element, attribute.getName());
    }

    private static boolean hasConflict(Map<XsdElementDeclaration, Map<String, Set<XmlExpandedName>>> nameConflicts,
        XsdElementDeclaration parent, XmlExpandedName name) {
        Map<String, Set<XmlExpandedName>> conflicts = nameConflicts.get(parent);
        return conflicts != null && conflicts.containsKey(name.local());
    }

}
