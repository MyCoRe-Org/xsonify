package org.mycore.xsonify.xsd;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.xerces.xs.XSComplexTypeDefinition;
import org.apache.xerces.xs.XSConstants;
import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.apache.xerces.xs.XSParticle;
import org.apache.xerces.xs.XSSimpleTypeDefinition;
import org.apache.xerces.xs.XSTypeDefinition;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * An element declaration of the schema, global or local, with what xsonify needs to know about its type: the child
 * elements its content model allows, its attributes, and its simple content.
 * <p>
 * There is exactly one instance per declaration, so instances can be compared by identity. A reference to a global
 * element is the global declaration itself. All instances are created when the schema is loaded and are immutable;
 * only the child order is built on first use ({@link #getChildOrder()}), which is thread-safe.
 * </p>
 */
public final class XsdElementDeclaration {

    private final XSElementDeclaration declaration;

    private final XmlExpandedName name;

    // set once by XsdModelBuilder, before the declaration is published
    private List<XsdElementDeclaration> childElements = List.of();

    private Map<XmlExpandedName, List<XsdElementDeclaration>> childElementIndex = Map.of();

    private Set<XmlExpandedName> repeatableChildElements = Set.of();

    private Set<XmlExpandedName> requiredChildElements = Set.of();

    private boolean hasAny;

    // the child order is built on first use: the schema and the content model until then, null for a simple type
    private XSModel childOrderModel;

    private XSParticle childOrderParticle;

    private volatile boolean childOrderBuilt;

    private XsdChildOrder childOrder;

    private List<XsdAttributeDeclaration> attributes = List.of();

    private Map<XmlExpandedName, XsdAttributeDeclaration> attributeIndex = Map.of();

    private boolean hasAnyAttribute;

    XsdElementDeclaration(XSElementDeclaration declaration) {
        this.declaration = declaration;
        this.name = new XmlExpandedName(declaration.getName(),
            declaration.getNamespace() != null ? declaration.getNamespace() : "");
    }

    void setContent(List<XsdElementDeclaration> childElements,
        Map<XmlExpandedName, List<XsdElementDeclaration>> childElementIndex,
        Set<XmlExpandedName> repeatableChildElements, Set<XmlExpandedName> requiredChildElements, boolean hasAny) {
        this.childElements = childElements;
        this.childElementIndex = childElementIndex;
        this.repeatableChildElements = repeatableChildElements;
        this.requiredChildElements = requiredChildElements;
        this.hasAny = hasAny;
    }

    /**
     * Sets what the child order is built from on first use, see {@link #getChildOrder()}.
     *
     * @param model    the schema
     * @param particle the content model, null if the complex type has no child elements
     */
    void setChildOrderSource(XSModel model, XSParticle particle) {
        this.childOrderModel = model;
        this.childOrderParticle = particle;
    }

    void setAttributes(List<XsdAttributeDeclaration> attributes,
        Map<XmlExpandedName, XsdAttributeDeclaration> attributeIndex, boolean hasAnyAttribute) {
        this.attributes = attributes;
        this.attributeIndex = attributeIndex;
        this.hasAnyAttribute = hasAnyAttribute;
    }

    public XmlExpandedName getName() {
        return name;
    }

    public String getLocalName() {
        return name.local();
    }

    /**
     * @return the namespace uri of the element, empty if it has no namespace
     */
    public String getUri() {
        return name.uri();
    }

    /**
     * @return true if this is a global (top-level) element declaration
     */
    public boolean isGlobal() {
        return declaration.getScope() == XSConstants.SCOPE_GLOBAL;
    }

    /**
     * @return true if the element is abstract: it can't appear in a document, only the members of its substitution
     * group can
     */
    public boolean isAbstract() {
        return declaration.getAbstract();
    }

    /**
     * @return true if the element is nillable: an instance can be empty with {@code xsi:nil="true"}
     */
    public boolean isNillable() {
        return declaration.getNillable();
    }

    /**
     * Returns the name of the type definition. Declarations with the same type name have the same type, so the name
     * identifies the type within the schema.
     *
     * @return the name of the simple or complex type, or null if the type is anonymous
     */
    public XmlExpandedName getTypeName() {
        XSTypeDefinition type = declaration.getTypeDefinition();
        if (type.getAnonymous() || type.getName() == null) {
            return null;
        }
        return new XmlExpandedName(type.getName(), type.getNamespace() != null ? type.getNamespace() : "");
    }

    /**
     * Checks if two declarations have the same type definition. The schema constraint <i>Element Declarations
     * Consistent</i> requires this for same-named elements in one content model.
     *
     * @param other the other declaration
     * @return true if both declarations have the same type definition
     */
    public boolean hasSameType(XsdElementDeclaration other) {
        return declaration.getTypeDefinition() == other.declaration.getTypeDefinition();
    }

    /**
     * @return true if the type of this element is a simple type: the element has text content and no attributes
     */
    public boolean hasSimpleType() {
        return declaration.getTypeDefinition().getTypeCategory() == XSTypeDefinition.SIMPLE_TYPE;
    }

    /**
     * @return the type of the text content: the simple type of this element, or the simple content of its complex
     * type; null if the element has element-only, mixed or empty content
     */
    public XsdSimpleTypeDefinition getSimpleContentType() {
        XSTypeDefinition type = declaration.getTypeDefinition();
        if (type.getTypeCategory() == XSTypeDefinition.SIMPLE_TYPE) {
            return new XsdSimpleTypeDefinition((XSSimpleTypeDefinition) type);
        }
        XSComplexTypeDefinition complexType = (XSComplexTypeDefinition) type;
        if (complexType.getContentType() == XSComplexTypeDefinition.CONTENTTYPE_SIMPLE) {
            return new XsdSimpleTypeDefinition(complexType.getSimpleType());
        }
        return null;
    }

    /**
     * @return true if the element has mixed content: text and child elements interleaved
     */
    public boolean isMixed() {
        XSTypeDefinition type = declaration.getTypeDefinition();
        return type.getTypeCategory() == XSTypeDefinition.COMPLEX_TYPE
            && ((XSComplexTypeDefinition) type).getContentType() == XSComplexTypeDefinition.CONTENTTYPE_MIXED;
    }

    /**
     * Returns the element declarations which can appear as children of this element, in the order of the content
     * model, without duplicates. Members of a substitution group are included after their head element.
     *
     * @return the child element declarations
     */
    public List<XsdElementDeclaration> getChildElements() {
        return childElements;
    }

    /**
     * Returns the declarations of the child elements with the given name. Usually there is at most one, several only
     * if same-named local elements are declared more than once in the content model.
     *
     * @param childName the name of the child element
     * @return the matching declarations in the order of the content model, empty if there are none
     */
    public List<XsdElementDeclaration> getChildElements(XmlExpandedName childName) {
        return childElementIndex.getOrDefault(childName, List.of());
    }

    /**
     * Checks if a child element can occur more than once in the content model of this element: its particle or an
     * enclosing particle has a {@code maxOccurs} greater than one, or the content model contains it more than once.
     *
     * @param childName the name of the child element
     * @return true if the child element is repeatable
     */
    public boolean isRepeatable(XmlExpandedName childName) {
        return repeatableChildElements.contains(childName);
    }

    /**
     * Checks if every valid instance of this element contains the child element at least once. This takes the whole
     * content model into account: a child of a choice is only required if every branch of the choice requires it, and
     * a child which can be replaced by a member of its substitution group is not required under its own name.
     *
     * @param childName the name of the child element
     * @return true if the child element is required
     */
    public boolean isRequired(XmlExpandedName childName) {
        return requiredChildElements.contains(childName);
    }

    /**
     * @return true if the content model contains an {@code xs:any} wildcard
     */
    public boolean hasAny() {
        return hasAny;
    }

    /**
     * Returns the order the content model allows for the child elements. It is built on first use, which only json2xml
     * needs, and kept.
     *
     * @return the order of the child elements, null if the element has a simple type or if the content model is too
     * large for it (see {@link XsdChildOrder})
     */
    public XsdChildOrder getChildOrder() {
        if (!childOrderBuilt) {
            buildChildOrder();
        }
        return childOrder;
    }

    private synchronized void buildChildOrder() {
        if (childOrderBuilt) {
            return;
        }
        if (childOrderModel != null) {
            // the declarations share the Xerces model, which isn't meant for concurrent use: one build at a time
            synchronized (childOrderModel) {
                childOrder = XsdChildOrder.of(childOrderModel, childOrderParticle);
            }
        }
        childOrderModel = null;
        childOrderParticle = null;
        childOrderBuilt = true;
    }

    /**
     * @return the attributes of this element, including inherited ones, without prohibited ones
     */
    public List<XsdAttributeDeclaration> getAttributes() {
        return attributes;
    }

    /**
     * @param attributeName the expanded name of the attribute; unqualified attributes have an empty namespace
     * @return the attribute, or null if this element has no such attribute
     */
    public XsdAttributeDeclaration getAttribute(XmlExpandedName attributeName) {
        return attributeIndex.get(attributeName);
    }

    /**
     * @return true if the element allows any attribute through an {@code xs:anyAttribute} wildcard
     */
    public boolean hasAnyAttribute() {
        return hasAnyAttribute;
    }

    @Override
    public String toString() {
        return name.toString();
    }

}
