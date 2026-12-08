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

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
