package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;

/**
 * Tests that members of a substitution group can appear in place of their head element.
 */
public class XsdSubstitutionGroupTest {

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("substitutionGroupTest.xsd");
    }

    @Test
    public void members() {
        XsdElementDeclaration drawing = xsd.getGlobalElementDeclaration(name("drawing"));
        assertEquals(List.of("title", "shape", "circle", "square", "roundedSquare"),
            drawing.getChildElements().stream().map(XsdElementDeclaration::getLocalName).toList());
        assertSame(xsd.getGlobalElementDeclaration(name("circle")),
            drawing.getChildElements(name("circle")).getFirst());
    }

    @Test
    public void repeatable() {
        XsdElementDeclaration drawing = xsd.getGlobalElementDeclaration(name("drawing"));
        assertFalse(drawing.isRepeatable(name("title")));
        // the members inherit the maxOccurs of the head's particle
        assertTrue(drawing.isRepeatable(name("circle")));
        assertTrue(drawing.isRepeatable(name("roundedSquare")));

        XsdElementDeclaration frame = xsd.getGlobalElementDeclaration(name("frame"));
        assertFalse(frame.isRepeatable(name("square")));
        assertFalse(frame.isRepeatable(name("roundedSquare")));
    }

    @Test
    public void required() {
        XsdElementDeclaration drawing = xsd.getGlobalElementDeclaration(name("drawing"));
        assertTrue(drawing.isRequired(name("title")));
        // one of the members is required, but none of them by name
        assertFalse(drawing.isRequired(name("shape")));
        assertFalse(drawing.isRequired(name("circle")));

        // square can be replaced by roundedSquare
        XsdElementDeclaration frame = xsd.getGlobalElementDeclaration(name("frame"));
        assertFalse(frame.isRequired(name("square")));
        assertFalse(frame.isRequired(name("roundedSquare")));

        // an abstract head with a single member: the member is required
        XsdElementDeclaration label = xsd.getGlobalElementDeclaration(name("label"));
        assertTrue(label.isRequired(name("text")));
        assertFalse(label.isRequired(name("content")));
    }

    @Test
    public void abstractElements() {
        assertTrue(xsd.getGlobalElementDeclaration(name("shape")).isAbstract());
        assertFalse(xsd.getGlobalElementDeclaration(name("circle")).isAbstract());
    }

    @Test
    public void resolvePath() throws Exception {
        List<XsdElementDeclaration> declarations = xsd.resolveDeclarationPath(XmlPath.of("/frame/roundedSquare"));
        assertSame(xsd.getGlobalElementDeclaration(name("roundedSquare")), declarations.getLast());
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, "");
    }

}
