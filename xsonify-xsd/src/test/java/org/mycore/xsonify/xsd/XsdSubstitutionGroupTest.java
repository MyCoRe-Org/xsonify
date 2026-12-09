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
    public void resolvePath() throws Exception {
        List<XsdElementDeclaration> declarations = xsd.resolveDeclarationPath(XmlPath.of("/frame/roundedSquare"));
        assertSame(xsd.getGlobalElementDeclaration(name("roundedSquare")), declarations.getLast());
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, "");
    }

}
