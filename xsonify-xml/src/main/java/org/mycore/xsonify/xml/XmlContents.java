package org.mycore.xsonify.xml;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.jdom2.Attribute;
import org.jdom2.Content;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.jdom2.Verifier;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.LineSeparator;
import org.jdom2.output.support.AbstractXMLOutputProcessor;
import org.jdom2.output.support.FormatStack;
import org.jdom2.util.NamespaceStack;

/**
 * The content of an element as xsonify sees it.
 * <p>
 * JDOM keeps everything a document contains. xsonify only looks at elements and text:
 * </p>
 * <ul>
 *     <li>comments, processing instructions and entity references are ignored</li>
 *     <li>adjacent text and CDATA nodes are one text (also when a comment was between them)</li>
 * </ul>
 * <p>
 * Whether a text which consists only of whitespace is content or formatting depends on the element:
 * {@link #getAllContent(Element)} keeps it, {@link #getContent(Element)} ignores it between child elements.
 * </p>
 */
public final class XmlContents {

    private XmlContents() {
    }

    /**
     * Returns the elements and texts of the element, see {@link XmlContents}. If the element has child elements, the
     * texts which consist only of whitespace are formatting and left out; the text of an element without child
     * elements is kept as it is. This is how xsonify reads an element without schema type. The elements are the
     * children of the element, the texts are new {@link Text} nodes without parent.
     *
     * @param element the element
     * @return the content in document order
     */
    public static List<Content> getContent(Element element) {
        List<Content> content = getAllContent(element);
        if (!element.getChildren().isEmpty()) {
            content.removeIf(child -> child instanceof Text text && Verifier.isAllXMLWhitespace(text.getText()));
        }
        return content;
    }

    /**
     * Returns the elements and texts of the element, see {@link XmlContents}, including the texts which consist only
     * of whitespace. The elements are the children of the element, the texts are new {@link Text} nodes without
     * parent.
     *
     * @param element the element
     * @return the content in document order
     */
    public static List<Content> getAllContent(Element element) {
        List<Content> content = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (Content child : element.getContent()) {
            if (child instanceof Text childText) {
                text.append(childText.getText());
            } else if (child instanceof Element) {
                addText(text, content);
                content.add(child);
            }
        }
        addText(text, content);
        return content;
    }

    private static void addText(StringBuilder text, List<Content> content) {
        if (text.isEmpty()) {
            return;
        }
        content.add(new Text(text.toString()));
        text.setLength(0);
    }

    /**
     * @param element the element
     * @return the texts of {@link #getContent(Element)}
     */
    public static List<String> getTexts(Element element) {
        return getContent(element).stream()
            .filter(Text.class::isInstance)
            .map(Content::getValue)
            .toList();
    }

    /**
     * @param element the element
     * @return true if the element has a text, see {@link #getContent(Element)}
     */
    public static boolean hasText(Element element) {
        return !getTexts(element).isEmpty();
    }

    /**
     * @param element the element
     * @return the concatenated texts of the element, see {@link #getContent(Element)}
     */
    public static String getText(Element element) {
        return String.join("", getTexts(element));
    }

    /**
     * Collapses each sequence of XML whitespace to a single space and removes leading and trailing whitespace.
     *
     * @param text the text
     * @return the normalized text
     */
    public static String normalize(String text) {
        return Text.normalizeString(text);
    }

    /**
     * Writes the content of the element as XML: the content of {@link #getAllContent(Element)} on every level, so the
     * whitespace is kept. Namespace declarations are only written if the element doesn't declare them already.
     *
     * @param element the element
     * @return the content as XML
     */
    public static String encodeContent(Element element) {
        NamespaceStack namespaces = new NamespaceStack(element.getNamespacesInScope().toArray(Namespace[]::new));
        return writeContent(copyContent(element, false), namespaces);
    }

    /**
     * Writes the content like {@link #encodeContent(Element)}, as an XML fragment whose child elements carry their own
     * namespace context. The empty default namespace is written explicitly so a receiver can insert the fragment under
     * a different default namespace.
     *
     * @param element the element
     * @return the content as XML
     */
    public static String encodeStandaloneContent(Element element) {
        // Leave the default namespace unspecified in the output context so even xmlns="" is written.
        NamespaceStack namespaces = new NamespaceStack(new Namespace[] { Namespace.XML_NAMESPACE });
        return writeContent(copyContent(element, true), namespaces);
    }

    private static String writeContent(List<Content> content, NamespaceStack namespaces) {
        StringWriter writer = new StringWriter();
        try {
            new ScopedOutputProcessor().process(writer, namespaces, content);
        } catch (IOException ioException) {
            // StringWriter doesn't throw
            throw new IllegalStateException(ioException);
        }
        return writer.toString();
    }

    private static List<Content> copyContent(Element element, boolean standalone) {
        List<Content> content = getAllContent(element);
        List<Content> copy = new ArrayList<>(content.size());
        for (Content child : content) {
            if (child instanceof Element childElement) {
                Element childCopy = new Element(childElement.getName(), childElement.getNamespace());
                childElement.getAdditionalNamespaces().forEach(childCopy::addNamespaceDeclaration);
                if (childElement.hasAttributes()) {
                    for (Attribute attribute : childElement.getAttributes()) {
                        childCopy.setAttribute(attribute.clone());
                    }
                }
                childCopy.addContent(copyContent(childElement, standalone));
                if (standalone) {
                    addFragmentNamespaces(childElement, childCopy);
                }
                copy.add(childCopy);
            } else {
                copy.add(child);
            }
        }
        return copy;
    }

    private static void addFragmentNamespaces(Element original, Element copy) {
        for (Namespace namespace : original.getNamespacesInScope()) {
            if (XmlNamespaces.same(namespace, original.getNamespace())
                || XmlNamespaces.same(namespace, Namespace.XML_NAMESPACE)) {
                continue;
            }
            String prefix = namespace.getPrefix();
            // JDOM writes bindings for names. Values may also contain QNames, whose bindings JDOM cannot infer.
            if (prefix.isEmpty() || containsPrefixInValue(copy, prefix + ":")) {
                copy.addNamespaceDeclaration(namespace);
            }
        }
    }

    private static boolean containsPrefixInValue(Element element, String prefixWithColon) {
        return element.getAttributes().stream().anyMatch(attribute -> attribute.getValue().contains(prefixWithColon))
            || element.getContent().stream()
                .anyMatch(content -> content instanceof Text text && text.getText().contains(prefixWithColon));
    }

    /**
     * Parses XML content and applies the filtering of {@link #getAllContent(Element)} at every level.
     *
     * @param content    the content as XML
     * @param namespaces the namespaces in scope of the content
     * @return the content, without parent
     * @throws XmlException if the content isn't well-formed
     */
    public static List<Content> decodeContent(String content, Collection<Namespace> namespaces) throws XmlException {
        StringBuilder xml = new StringBuilder("<root");
        for (Namespace namespace : namespaces) {
            if (!XmlNamespaces.isDefaultNamespace(namespace)) {
                xml.append(' ').append(XmlNamespaces.toDeclaration(namespace));
            }
        }
        xml.append('>').append(content).append("</root>");
        try {
            Element root = new SAXBuilder().build(new StringReader(xml.toString())).getRootElement();
            return copyContent(root, false);
        } catch (JDOMException | IOException exception) {
            throw new XmlException("Unable to decode content " + content, exception);
        }
    }

    /**
     * Writes an XML fragment with the supplied namespaces in scope.
     */
    private static final class ScopedOutputProcessor extends AbstractXMLOutputProcessor {

        void process(Writer out, NamespaceStack namespaceStack, List<Content> content) throws IOException {
            // line separator NONE: otherwise JDOM writes the line breaks of texts as \r\n
            FormatStack formatStack = new FormatStack(Format.getRawFormat().setLineSeparator(LineSeparator.NONE));
            printContent(out, formatStack, namespaceStack, buildWalker(formatStack, content, true));
            out.flush();
        }

    }

}
