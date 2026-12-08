package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The XML written by {@link XmlDocument#toXml(boolean)} has to be well-formed and has to keep the text. Up to 1.2,
 * text and attribute values were not escaped and text was always normalized.
 */
public class XmlOutputTest {

    @Test
    public void escapesText() {
        XmlElement element = new XmlElement("a");
        element.addText("1 < 2 & 3 > 0 ]]> ]> \r");

        assertEquals("<a>1 &lt; 2 &amp; 3 > 0 ]]&gt; ]> &#13;</a>", element.toXml());
    }

    @Test
    public void escapesAttributes() {
        XmlElement element = new XmlElement("a");
        element.setAttribute("href", "https://example.org/?a=1&b=\"2\"<3>\t\n\r", XmlNamespace.EMPTY);

        assertEquals("<a href=\"https://example.org/?a=1&amp;b=&quot;2&quot;&lt;3>&#9;&#10;&#13;\"/>",
            element.toXml());
    }

    @Test
    public void escapesNamespaceUri() {
        XmlNamespace namespace = new XmlNamespace("x", "https://example.org/ns?a=1&b=2");

        assertEquals("xmlns:x=\"https://example.org/ns?a=1&amp;b=2\"", namespace.toString());
    }

    @Test
    public void keepsWhitespace() {
        XmlElement element = new XmlElement("nonSort");
        element.addText("Die ");

        assertEquals("<nonSort>Die </nonSort>", element.toXml());
    }

    @Test
    public void parseWriteParse() throws Exception {
        // whitespace-only text between elements is dropped by the parser, so there is none
        String xml = "<root xmlns:x=\"urn:x\" a=\"x &amp; &quot;y&quot; &lt;z>\">"
            + "<title>  Science &amp; Technology:  &lt;tags>\n    over two lines </title>"
            + "<x:mixed>Open <b>S</b> ource &amp; more</x:mixed>"
            + "<nonSort>Die </nonSort>"
            + "</root>";
        XmlDocument document = parse(xml);

        String written = document.toXml(false);
        XmlDocument reparsed = parse(written);

        assertEquals(xml, written);
        XmlEqualityChecker.EqualityResult result = new XmlEqualityChecker()
            .equalsWithResult(document.getRoot(), reparsed.getRoot());
        assertTrue(result.isEqual(), result::getDifference);
        assertEquals("  Science & Technology:  <tags>\n    over two lines ",
            reparsed.getRoot().getElements().get(0).getContent().stream()
                .map(content -> ((XmlText) content).get())
                .reduce("", String::concat));
    }

    @Test
    public void prettyXmlIsEscaped() throws Exception {
        XmlDocument document = parse("<a b=\"&amp;\">&lt;&amp;</a>");

        assertEquals("<a b=\"&amp;\">&lt;&amp;</a>\n", document.toXml(true));
    }

    @Test
    public void encodeContentEscapes() throws Exception {
        XmlDocument document = parse("<a>  x &amp; y\n <b c=\"&quot;\">1 &lt; 2</b>; z </a>");

        String encoded = document.getRoot().encodeContent(StandardCharsets.UTF_8);
        List<XmlContent> decoded = XmlElement.decodeContent(encoded, StandardCharsets.UTF_8);

        // still normalized like in 1.2, but escaped so it can be decoded again
        assertEquals("x &amp; y <b c=\"&quot;\">1 &lt; 2</b>; z", encoded);
        assertEquals("x & y ", ((XmlText) decoded.get(0)).get());
        XmlElement b = (XmlElement) decoded.get(1);
        assertEquals("\"", b.getAttribute("c"));
        assertEquals("1 < 2", b.getText());
    }

    @Test
    public void encodeContentKeepsGreaterThan() throws Exception {
        // the JSON of mixed content with '>' is the same as in 1.2
        XmlDocument document = parse("<a>x &gt; y <b c=\"&gt;\">z</b></a>");

        assertEquals("x > y <b c=\">\">z</b>", document.getRoot().encodeContent(StandardCharsets.UTF_8));
    }

    private static XmlDocument parse(String xml) throws Exception {
        return new XmlSaxParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
    }

}
