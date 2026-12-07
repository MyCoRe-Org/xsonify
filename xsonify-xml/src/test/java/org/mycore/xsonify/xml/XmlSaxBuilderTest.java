package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

public class XmlSaxBuilderTest {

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
