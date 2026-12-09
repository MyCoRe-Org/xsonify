package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;

/**
 * Tests {@link Xsd#resolveDeclarationPath(XmlPath)} for repeated local element declarations with the same name.
 *
 * @see <a href="https://github.com/MyCoRe-Org/xsonify/issues/2">issue #2</a>
 */
public class XsdResolvePathTest {

    private static final XmlExpandedName INTEGER = new XmlExpandedName("integer", "http://www.w3.org/2001/XMLSchema");

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
    }

    @Test
    public void repeatedElementInSequence() throws Exception {
        assertIntegerElement("/sequence/a");
    }

    @Test
    public void repeatedElementInExtension() throws Exception {
        assertIntegerElement("/extension/a");
    }

    @Test
    public void repeatedElementWithoutType() throws Exception {
        List<XsdElementDeclaration> declarations = xsd.resolveDeclarationPath(XmlPath.of("/untyped/a"));
        assertEquals(2, declarations.size());
        assertEquals("a", declarations.get(1).getLocalName());
        assertFalse(declarations.get(1).hasSimpleType());
    }

    @Test
    public void repeatedElementWithDifferentTypes() {
        assertThrows(XsdAmbiguousNodeException.class, () -> xsd.resolveDeclarationPath(XmlPath.of("/invalid/a")));
    }

    private static void assertIntegerElement(String path) throws Exception {
        List<XsdElementDeclaration> declarations = xsd.resolveDeclarationPath(XmlPath.of(path));
        assertEquals(2, declarations.size());
        XsdElementDeclaration a = declarations.get(1);
        assertEquals("a", a.getLocalName());
        assertEquals(INTEGER, a.getSimpleContentType().getName());
    }

}
