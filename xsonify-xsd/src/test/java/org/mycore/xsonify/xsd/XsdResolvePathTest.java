package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.node.XsdElement;
import org.mycore.xsonify.xsd.node.XsdNode;

/**
 * Tests {@link Xsd#resolvePath(XmlPath)} for repeated local element declarations with the same name.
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
        List<? extends XsdNode> nodes = xsd.resolvePath(XmlPath.of("/untyped/a"));
        assertEquals(2, nodes.size());
        assertEquals("a", nodes.get(1).getName().local());
    }

    @Test
    public void repeatedElementWithDifferentTypes() {
        assertThrows(XsdAmbiguousNodeException.class, () -> xsd.resolvePath(XmlPath.of("/invalid/a")));
    }

    private static void assertIntegerElement(String path) throws Exception {
        List<? extends XsdNode> nodes = xsd.resolvePath(XmlPath.of(path));
        assertEquals(2, nodes.size());
        XsdElement a = (XsdElement) nodes.get(1);
        assertEquals("a", a.getName().local());
        assertEquals(INTEGER, a.getDatatypeName());
    }

}
