package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

public class XmlSaxBuilderTest {

    /**
     * SAX reports a character reference as a separate chunk of text. A whitespace-only chunk inside a text used to be
     * dropped.
     */
    @Test
    public void characterReferences() throws Exception {
        assertEquals("line1\nline2", parse("<r>line1&#10;line2</r>").getRoot().getText());
        assertEquals("a\tb", parse("<r>a&#9;b</r>").getRoot().getText());
        assertEquals("x &  y", parse("<r>x &amp;  y</r>").getRoot().getText());
    }

    /**
     * Whitespace between elements is dropped, except a single space; other characters which only look blank, such as
     * the ideographic space U+3000, are text.
     */
    @Test
    public void whitespaceBetweenElements() throws Exception {
        assertEquals(3, parse("<r><b>A</b>　<i>B</i></r>").getRoot().getContent().size());
        assertEquals("　", parse("<r><b>A</b>　<i>B</i></r>").getRoot().getText());
        assertEquals(3, parse("<r><b>A</b> <i>B</i></r>").getRoot().getContent().size());
        assertEquals(2, parse("<r><b>A</b>\n  <i>B</i></r>").getRoot().getContent().size());
    }

    /**
     * The end of a declaration used to remove the prefix instead of restoring the binding it shadowed: after an element
     * with xmlns="", its following siblings lost the default namespace of their parent.
     */
    @Test
    public void defaultNamespaceRestoredAfterUndeclaration() throws Exception {
        XmlDocument document = parse("<r xmlns=\"urn:a\"><x><y xmlns=\"\">t</y></x><z/></r>");
        XmlElement x = document.getRoot().getElements().get(0);
        XmlElement y = x.getElements().get(0);
        XmlElement z = document.getRoot().getElements().get(1);

        assertEquals("urn:a", x.getNamespace().uri());
        assertEquals("", y.getNamespace().uri());
        assertEquals("urn:a", z.getNamespace().uri());
        assertEquals("<r xmlns=\"urn:a\"><x><y xmlns=\"\">t</y></x><z/></r>", document.toXml(false));
    }

    /**
     * A prefix declared again with another namespace deeper in the tree is bound to its old namespace afterwards.
     */
    @Test
    public void prefixRestoredAfterRedeclaration() throws Exception {
        XmlDocument document = parse("""
            <p:r xmlns:p="urn:a"><p:x xmlns:p="urn:b"><p:y p:att="1"/></p:x><p:z p:att="2"/></p:r>""");
        XmlElement x = document.getRoot().getElements().get(0);
        XmlElement y = x.getElements().getFirst();
        XmlElement z = document.getRoot().getElements().get(1);

        assertEquals("urn:b", x.getNamespace().uri());
        assertEquals("urn:b", y.getNamespace().uri());
        assertEquals("urn:b", y.getAttributes().getFirst().getNamespace().uri());
        assertEquals("urn:a", z.getNamespace().uri());
        assertEquals("urn:a", z.getAttributes().getFirst().getNamespace().uri());
    }

    /**
     * A declaration repeating the binding in scope isn't an additional namespace of the element (as before).
     */
    @Test
    public void redundantDeclaration() throws Exception {
        XmlDocument document = parse("<r xmlns:p=\"urn:a\"><x xmlns:p=\"urn:a\" xmlns:q=\"urn:q\"/></r>");
        XmlElement x = document.getRoot().getElements().get(0);

        assertEquals(1, x.getAdditionalNamespaces().size());
        assertEquals("q", x.getAdditionalNamespaces().get(0).prefix());
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
