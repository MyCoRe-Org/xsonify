package org.mycore.xsonify.xsd;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.xerces.xs.XSAttributeUse;
import org.apache.xerces.xs.XSComplexTypeDefinition;
import org.apache.xerces.xs.XSConstants;
import org.apache.xerces.xs.XSElementDeclaration;
import org.apache.xerces.xs.XSModel;
import org.apache.xerces.xs.XSModelGroup;
import org.apache.xerces.xs.XSNamedMap;
import org.apache.xerces.xs.XSObjectList;
import org.apache.xerces.xs.XSParticle;
import org.apache.xerces.xs.XSTerm;
import org.apache.xerces.xs.XSTypeDefinition;
import org.apache.xerces.xs.XSWildcard;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * Creates the {@link XsdElementDeclaration}s of a schema from its Xerces {@link XSModel}: one instance per
 * declaration, for every element reachable from a global element.
 */
final class XsdModelBuilder {

    private final XSModel model;

    // by identity: Xerces' equals() is not meant to tell declarations apart
    private final Map<XSElementDeclaration, XsdElementDeclaration> declarations = new IdentityHashMap<>();

    // all declarations in the order they were found
    private final List<XsdElementDeclaration> declarationList = new ArrayList<>();

    private final Deque<XSElementDeclaration> toBuild = new ArrayDeque<>();

    XsdModelBuilder(XSModel model) {
        this.model = model;
    }

    /**
     * Builds the declarations. Afterwards {@link #getDeclarations()} returns all of them.
     *
     * @return the global element declarations by name, in the order of the schema
     */
    Map<XmlExpandedName, XsdElementDeclaration> build() {
        Map<XmlExpandedName, XsdElementDeclaration> globalElements = new LinkedHashMap<>();
        XSNamedMap globalDeclarations = model.getComponents(XSConstants.ELEMENT_DECLARATION);
        for (int i = 0; i < globalDeclarations.getLength(); i++) {
            XsdElementDeclaration declaration = get((XSElementDeclaration) globalDeclarations.item(i));
            globalElements.put(declaration.getName(), declaration);
        }
        while (!toBuild.isEmpty()) {
            XSElementDeclaration declaration = toBuild.pop();
            buildContent(declaration);
        }
        return globalElements;
    }

    /**
     * @return all element declarations reachable from a global element, global and local ones
     */
    List<XsdElementDeclaration> getDeclarations() {
        return List.copyOf(declarationList);
    }

    private XsdElementDeclaration get(XSElementDeclaration declaration) {
        return declarations.computeIfAbsent(declaration, d -> {
            toBuild.push(d);
            XsdElementDeclaration created = new XsdElementDeclaration(d);
            declarationList.add(created);
            return created;
        });
    }

    private void buildContent(XSElementDeclaration xsDeclaration) {
        XsdElementDeclaration declaration = declarations.get(xsDeclaration);
        XSTypeDefinition type = xsDeclaration.getTypeDefinition();
        if (type.getTypeCategory() != XSTypeDefinition.COMPLEX_TYPE) {
            return;
        }
        XSComplexTypeDefinition complexType = (XSComplexTypeDefinition) type;

        // content model
        ContentCollector content = new ContentCollector();
        if (complexType.getParticle() != null) {
            content.collect(complexType.getParticle(), false);
        }
        Map<XmlExpandedName, List<XsdElementDeclaration>> childIndex = new LinkedHashMap<>();
        content.children.forEach((name, set) -> childIndex.put(name, List.copyOf(set)));
        List<XsdElementDeclaration> childElements = content.children.values().stream()
            .flatMap(Set::stream)
            .toList();
        declaration.setContent(childElements, Map.copyOf(childIndex), Set.copyOf(content.repeatable),
            content.hasAny);

        // attributes
        List<XsdAttributeDeclaration> attributes = new ArrayList<>();
        Map<XmlExpandedName, XsdAttributeDeclaration> attributeIndex = new HashMap<>();
        XSObjectList attributeUses = complexType.getAttributeUses();
        for (int i = 0; i < attributeUses.getLength(); i++) {
            XsdAttributeDeclaration attribute = new XsdAttributeDeclaration((XSAttributeUse) attributeUses.item(i));
            attributes.add(attribute);
            attributeIndex.putIfAbsent(attribute.getName(), attribute);
        }
        declaration.setAttributes(List.copyOf(attributes), Map.copyOf(attributeIndex),
            complexType.getAttributeWildcard() != null);
    }

    /**
     * Walks the particles of a content model.
     */
    private final class ContentCollector {

        private final Map<XmlExpandedName, Set<XsdElementDeclaration>> children = new LinkedHashMap<>();

        private final Set<XmlExpandedName> seen = new HashSet<>();

        private final Set<XmlExpandedName> repeatable = new HashSet<>();

        private boolean hasAny;

        void collect(XSParticle particle, boolean repeated) {
            boolean repeatedHere = repeated || particle.getMaxOccursUnbounded() || particle.getMaxOccurs() > 1;
            XSTerm term = particle.getTerm();
            if (term instanceof XSElementDeclaration element) {
                add(element, repeatedHere);
                // members of the substitution group can appear in place of the head element
                XSObjectList members = model.getSubstitutionGroup(element);
                for (int i = 0; members != null && i < members.getLength(); i++) {
                    add((XSElementDeclaration) members.item(i), repeatedHere);
                }
            } else if (term instanceof XSModelGroup group) {
                XSObjectList particles = group.getParticles();
                for (int i = 0; i < particles.getLength(); i++) {
                    collect((XSParticle) particles.item(i), repeatedHere);
                }
            } else if (term instanceof XSWildcard) {
                hasAny = true;
            }
        }

        private void add(XSElementDeclaration xsElement, boolean repeated) {
            XsdElementDeclaration element = get(xsElement);
            XmlExpandedName name = element.getName();
            // a name which appears more than once in the content model is repeatable as well
            if (repeated || !seen.add(name)) {
                repeatable.add(name);
            }
            children.computeIfAbsent(name, n -> new LinkedHashSet<>()).add(element);
        }

    }

}
