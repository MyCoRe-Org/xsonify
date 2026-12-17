package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.util.List;

import org.jdom2.Content;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.Test;

public class XmlContentsTest {

    private static final String TEXT_ORIGINAL = """
        The dissemination of soil
        tares in the potato and sugar beet processing industry is one of the main paths for the spread of potato
        cyst nematodes (PCN), a severe quarantine pest.""";

    private static final String TEXT_NORMALIZED = "The dissemination of soil tares in the potato and sugar beet "
        + "processing industry is one of the main paths for the spread of potato cyst nematodes (PCN), a severe "
        + "quarantine pest.";

    @Test
    public void normalize() {
        assertEquals(TEXT_NORMALIZED, XmlContents.normalize(TEXT_ORIGINAL));
        assertEquals(TEXT_NORMALIZED, XmlContents.normalize(TEXT_NORMALIZED));
        assertEquals("a b", XmlContents.normalize(" \t a \r\n b \n"));
    }

    @Test
    public void whitespaceBetweenElementsIsFormatting() throws Exception {
        Element root = parse("<root>\n  <a/>\n  <b/> <c/>\n</root>");

        List<Content> content = XmlContents.getContent(root);

        // also a single space
        assertEquals(3, content.size());
        assertTrue(content.stream().allMatch(Element.class::isInstance));
        // the text of an element without child elements is kept
        assertEquals("\n  ", XmlContents.getText(parse("<a>\n  </a>")));
        assertEquals("x", XmlContents.getText(parse("<a>\n  <b/> x</a>")).strip());
    }

    @Test
    public void allContentKeepsWhitespace() throws Exception {
        Element root = parse("<root>\n  <a/>\n  <b/> <c/>\n</root>");

        List<String> texts = XmlContents.getAllContent(root).stream()
            .map(content -> content instanceof Text text ? text.getText() : "<" + ((Element) content).getName() + ">")
            .toList();

        assertEquals(List.of("\n  ", "<a>", "\n  ", "<b>", " ", "<c>", "\n"), texts);
        assertEquals(List.of(), XmlContents.getAllContent(parse("<a/>")));
    }

    @Test
    public void commentsAndProcessingInstructionsAreIgnored() throws Exception {
        Element root = parse("<root>a<!-- comment -->b<?pi data?><![CDATA[<c>]]>&amp;</root>");

        List<Content> content = XmlContents.getContent(root);

        assertEquals(1, content.size());
        assertEquals("ab<c>&", XmlContents.getText(root));
    }

    @Test
    public void characterReferencesAreOneText() throws Exception {
        // a SAX parser may report the text in several chunks around a character reference
        Element root = parse("<root>&#10;&#10;</root>");

        assertEquals("\n\n", XmlContents.getText(root));
        assertEquals("a\nb", XmlContents.getText(parse("<root>a&#10;b</root>")));
    }

    @Test
    public void encodeContent() throws Exception {
        Element root = parse("<root xmlns:x=\"urn:x\"><p>  x &amp; y\n <x:b c=\"&quot;\">1 &lt;  2</x:b>; "
            + "<y:c xmlns:y=\"urn:y\">z</y:c><!-- c --> </p></root>");
        Element p = root.getChild("p");

        // namespaces declared by an ancestor are not declared again, the whitespace is kept
        assertEquals("  x &amp; y\n <x:b c=\"&quot;\">1 &lt;  2</x:b>; <y:c xmlns:y=\"urn:y\">z</y:c> ",
            XmlContents.encodeContent(p));
    }

    @Test
    public void decodeContent() throws Exception {
        Namespace x = Namespace.getNamespace("x", "urn:x");

        List<Content> content = XmlContents.decodeContent("x &amp; y <x:b c=\"&quot;\">1 &lt; 2</x:b>",
            List.of(x, Namespace.XML_NAMESPACE, Namespace.NO_NAMESPACE));

        assertEquals("x & y ", content.get(0).getValue());
        Element b = assertInstanceOf(Element.class, content.get(1));
        assertEquals(x, b.getNamespace());
        assertEquals("\"", b.getAttributeValue("c"));
        assertEquals("1 < 2", b.getText());
        assertTrue(content.stream().allMatch(child -> child.getParent() == null));

        assertThrows(XmlException.class, () -> XmlContents.decodeContent("<y:b/>", List.of(x)));
    }

    @Test
    public void decodeContentFiltersAllLevels() throws Exception {
        List<Content> content = XmlContents.decodeContent(
            "a<!-- join -->b<?note here?><![CDATA[c]]><child>\n  <!-- nested --><?n p?><a/> <b/>\n</child>\n",
            List.of());

        // comments and processing instructions are removed, whitespace is kept
        assertEquals(3, content.size());
        assertEquals("abc", assertInstanceOf(Text.class, content.getFirst()).getText());
        assertEquals("\n", assertInstanceOf(Text.class, content.getLast()).getText());
        Element child = assertInstanceOf(Element.class, content.get(1));
        assertEquals(5, child.getContentSize());
        assertEquals("\n  ", assertInstanceOf(Text.class, child.getContent(0)).getText());
        assertEquals(" ", assertInstanceOf(Text.class, child.getContent(2)).getText());
        assertTrue(content.stream().allMatch(node -> node.getParent() == null));
    }

    @Test
    public void namespacesComparePrefixes() {
        Namespace a = Namespace.getNamespace("a", "urn:x");
        Namespace b = Namespace.getNamespace("b", "urn:x");

        // JDOM compares the URIs only
        assertEquals(a, b);
        assertFalse(XmlNamespaces.same(a, b));
        assertFalse(new XmlName("n", a).equals(new XmlName("n", b)));
        assertEquals(new XmlName("n", a).expandedName(), new XmlName("n", b).expandedName());
    }

    @Test
    public void ancestorStrategySkipsCollisions() throws Exception {
        // both children declare x, but the common ancestor binds x to another namespace
        Element root = parse("<x:root xmlns:x=\"urn:other\"><a xmlns:x=\"urn:x\" x:v=\"1\"/>"
            + "<b xmlns:x=\"urn:x\" x:v=\"2\"/><c><d xmlns:y=\"urn:y\" y:v=\"3\"/><e xmlns:y=\"urn:y\"/></c></x:root>");

        new XmlNamespaceDeclarationAncestorStrategy().apply(root);

        Element c = root.getChild("c");
        assertEquals("urn:x", root.getChild("a").getNamespace("x").getURI());
        assertEquals(List.of(Namespace.getNamespace("y", "urn:y")), c.getAdditionalNamespaces());
        assertTrue(c.getChild("d").getAdditionalNamespaces().isEmpty());
        assertTrue(c.getChild("e").getAdditionalNamespaces().isEmpty());
    }

    @Test
    public void ancestorStrategyPreservesPrefixRebindings() throws Exception {
        Element root = parse("""
            <root><a xmlns:p="urn:a"><b xmlns:p="urn:b"><leaf xmlns:p="urn:a" ref="p:x"/></b></a></root>
            """);

        new XmlNamespaceDeclarationAncestorStrategy().apply(root);

        Element leaf = root.getChild("a").getChild("b").getChild("leaf");
        assertEquals("urn:a", leaf.getNamespace("p").getURI());
    }

    @Test
    public void ancestorStrategyHandlesRootDeclaration() throws Exception {
        Element root = parse("""
            <root xmlns:p="urn:a"><b xmlns:p="urn:b"><leaf xmlns:p="urn:a" ref="p:x"/></b></root>
            """);

        new XmlNamespaceDeclarationAncestorStrategy().apply(root);

        assertEquals("urn:a", root.getNamespace("p").getURI());
        assertEquals("urn:a", root.getChild("b").getChild("leaf").getNamespace("p").getURI());
    }

    @Test
    public void ancestorStrategyPreservesInheritedBindingAtCommonAncestor() throws Exception {
        Element root = parse("""
            <root xmlns:p="urn:b"><branch><a xmlns:p="urn:a"/><b xmlns:p="urn:a"/><c ref="p:x"/></branch></root>
            """);

        new XmlNamespaceDeclarationAncestorStrategy().apply(root);

        assertEquals("urn:b", root.getChild("branch").getChild("c").getNamespace("p").getURI());
    }

    @Test
    public void rootStrategyPreservesDefaultDeclarations() throws Exception {
        Element root = parse("""
            <root xmlns="urn:root" xmlns:p="urn:p">
              <p:reset xmlns="" ref="item"/>
              <p:box xmlns="urn:box" xmlns:alias="urn:box" ref="item"/>
            </root>
            """);

        new XmlNamespaceDeclarationRootStrategy().apply(root);

        Element reset = root.getChildren().getFirst();
        Element box = root.getChildren().getLast();
        assertEquals("", XmlNamespaces.resolve(reset, "").getURI());
        assertEquals("urn:box", XmlNamespaces.resolve(box, "").getURI());
        assertEquals(List.of(""), box.getAdditionalNamespaces().stream().map(Namespace::getPrefix).toList());
        assertEquals("urn:box", root.getNamespace("alias").getURI());
    }

    private static Element parse(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml)).getRootElement();
    }

}
