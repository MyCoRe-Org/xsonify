package org.mycore.xsonify.xml;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class XmlElementTest {

    /**
     * An element without namespace below an element with a default namespace has to undeclare the default namespace
     * (xmlns=""), otherwise it would be in the default namespace when the xml is parsed again.
     */
    @Test
    void emptyNamespaceBelowDefaultNamespace() throws Exception {
        XmlNamespace x = new XmlNamespace("", "urn:x");
        XmlElement root = new XmlElement(new XmlName("r", x), null);
        XmlElement child = new XmlElement(new XmlName("b", XmlNamespace.EMPTY), null);
        root.addElement(child);
        XmlElement grandChild = new XmlElement(new XmlName("c", XmlNamespace.EMPTY), null);
        child.addElement(grandChild);

        assertEquals(XmlNamespace.EMPTY, child.getNamespace(""));
        assertEquals(XmlNamespace.EMPTY, child.getNamespacesIntroduced().get(""));
        assertTrue(grandChild.getNamespacesIntroduced().isEmpty());
        assertEquals("<r xmlns=\"urn:x\"><b xmlns=\"\"><c/></b></r>", root.toXml());

        // parse the output again
        XmlDocument parsed = new XmlSaxParser().parse(
            new ByteArrayInputStream(root.toXml().getBytes(StandardCharsets.UTF_8)));
        XmlElement parsedChild = parsed.getRoot().getElements().get(0);
        assertEquals(XmlNamespace.EMPTY, parsedChild.getNamespace());
        assertEquals(XmlNamespace.EMPTY, parsedChild.getElements().get(0).getNamespace());
        assertEquals(root.toXml(), parsed.getRoot().toXml());
    }

    @Test
    void testSortOrder() {
        XmlElement root = new XmlElement("root");
        XmlElement a = new XmlElement("a");
        XmlElement b = new XmlElement("b");
        XmlElement c = new XmlElement("c");

        root.addElement(a);
        root.addElement(b);
        root.addText(new XmlText("text1"));
        root.addElement(c);
        root.addText(new XmlText("text2"));

        List<XmlElement> newOrder = Arrays.asList(b, c, a);
        root.sort(newOrder);

        // Check the order in the elements list
        assertEquals("b", root.getElements().get(0).getLocalName());
        assertEquals("c", root.getElements().get(1).getLocalName());
        assertEquals("a", root.getElements().get(2).getLocalName());

        // Check the order in the content list
        assertEquals("b", ((XmlElement) root.getContent().get(0)).getLocalName());
        assertEquals("c", ((XmlElement) root.getContent().get(1)).getLocalName());
        assertEquals("text1", ((XmlText) root.getContent().get(2)).get());
        assertEquals("a", ((XmlElement) root.getContent().get(3)).getLocalName());
        assertEquals("text2", ((XmlText) root.getContent().get(4)).get());
    }

    @Test
    void testInvalidSortOrder() {
        XmlElement root = new XmlElement("root");
        XmlElement a = new XmlElement("a");
        XmlElement b = new XmlElement("b");
        XmlElement c = new XmlElement("c");

        root.addElement(a);
        root.addElement(b);
        root.addText(new XmlText("text1"));
        root.addElement(c);
        root.addText(new XmlText("text2"));

        List<XmlElement> invalidOrder = Arrays.asList(b, c);  // Use previously instantiated XmlElements

        IllegalArgumentException illegalArgumentException = assertThrows(
            IllegalArgumentException.class,
            () -> root.sort(invalidOrder)
        );
        assertNotNull(illegalArgumentException);
    }

}
