package org.mycore.xsonify.xsd;

import org.apache.xerces.xs.XSAttributeDeclaration;
import org.apache.xerces.xs.XSAttributeUse;
import org.apache.xerces.xs.XSConstants;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * An attribute as it is used by an element: the attribute declaration together with the value constraint of the
 * use. The same global attribute (e.g. {@code xlink:type}) can be fixed to a different value in each element.
 */
public final class XsdAttributeDeclaration {

    private final XmlExpandedName name;

    private final XsdSimpleTypeDefinition type;

    private final String fixedValue;

    private final boolean required;

    XsdAttributeDeclaration(XSAttributeUse attributeUse) {
        XSAttributeDeclaration declaration = attributeUse.getAttrDeclaration();
        this.name = new XmlExpandedName(declaration.getName(),
            declaration.getNamespace() != null ? declaration.getNamespace() : "");
        this.type = declaration.getTypeDefinition() != null
            ? new XsdSimpleTypeDefinition(declaration.getTypeDefinition()) : null;
        this.fixedValue = getFixedValue(attributeUse, declaration);
        this.required = attributeUse.getRequired();
    }

    /**
     * Xerces only provides the canonical form of the value, e.g. {@code true} for {@code fixed="1"} of an
     * {@code xs:boolean}, not the value as written in the schema.
     */
    private static String getFixedValue(XSAttributeUse attributeUse, XSAttributeDeclaration declaration) {
        // the use (e.g. a reference to a global attribute) can fix the value, otherwise the declaration can
        if (attributeUse.getConstraintType() == XSConstants.VC_FIXED) {
            return attributeUse.getValueConstraintValue().getNormalizedValue();
        }
        if (declaration.getConstraintType() == XSConstants.VC_FIXED) {
            return declaration.getValueConstraintValue().getNormalizedValue();
        }
        return null;
    }

    /**
     * @return the expanded name of the attribute; unqualified attributes have an empty namespace
     */
    public XmlExpandedName getName() {
        return name;
    }

    public String getLocalName() {
        return name.local();
    }

    /**
     * @return the namespace uri of the attribute, empty for unqualified attributes
     */
    public String getUri() {
        return name.uri();
    }

    /**
     * @return the simple type of the attribute values
     */
    public XsdSimpleTypeDefinition getType() {
        return type;
    }

    /**
     * @return the fixed value of the attribute in this element, or null if the value isn't fixed
     */
    public String getFixedValue() {
        return fixedValue;
    }

    /**
     * @return true if the attribute is required in this element ({@code use="required"})
     */
    public boolean isRequired() {
        return required;
    }

    @Override
    public String toString() {
        return "@" + name;
    }

}
