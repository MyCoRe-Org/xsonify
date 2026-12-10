package org.mycore.xsonify.xml;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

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
 *     <li>text which consists only of whitespace is formatting and ignored, except a single space (e.g. between two
 *     elements of mixed content)</li>
 * </ul>
 */
public final class XmlContents {

    private XmlContents() {
    }

    /**
     * Returns the elements and texts of the element, see {@link XmlContents}. The elements are the children of the
     * element, the texts are new {@link Text} nodes without parent.
     *
     * @param element the element
     * @return the content in document order
     */
    public static List<Content> getContent(Element element) {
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
        String value = text.toString();
        text.setLength(0);
        if (Verifier.isAllXMLWhitespace(value) && !value.equals(" ")) {
            return;
        }
        content.add(new Text(value));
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
     * @param element the element
     * @return the concatenated texts of the element, each normalized with {@link #normalize(String)}
     */
    public static String getTextNormalized(Element element) {
        return getTexts(element).stream().map(XmlContents::normalize).collect(Collectors.joining());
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
     * Returns the content like {@link #getContent(Element)}, with normalized texts. The texts are normalized as one
     * text, not one by one: whitespace between a text and an element is kept as a single space, whitespace at the
     * start and the end of the content is removed.
     *
     * @param element the element
     * @return the content in document order
     */
    public static List<Content> getNormalizedContent(Element element) {
        List<Content> content = getContent(element);
        int last = content.size() - 1;
        for (int i = 0; i <= last; i++) {
            if (content.get(i) instanceof Text text) {
                text.setText(normalize(text.getText(), i > 0, i < last));
            }
        }
        return content;
    }

    private static String normalize(String text, boolean keepLeading, boolean keepTrailing) {
        String normalized = normalize(text);
        boolean leading = keepLeading && Verifier.isXMLWhitespace(text.charAt(0));
        boolean trailing = keepTrailing && Verifier.isXMLWhitespace(text.charAt(text.length() - 1));
        if (normalized.isEmpty()) {
            return leading && trailing ? " " : "";
        }
        return (leading ? " " : "") + normalized + (trailing ? " " : "");
    }

    /**
     * Writes the content of the element as XML: the content of {@link #getContent(Element)}, or of
     * {@link #getNormalizedContent(Element)} on every level. Namespace declarations are only written if the element
     * doesn't declare them already.
     *
     * @param element   the element
     * @param normalize whether the texts are normalized
     * @return the content as XML
     */
    public static String encodeContent(Element element, boolean normalize) {
        NamespaceStack namespaces = new NamespaceStack(element.getNamespacesInScope().toArray(Namespace[]::new));
        return writeContent(copyContent(element, normalize, false), namespaces);
    }

    /**
     * Writes the content as an XML fragment whose child elements carry their own namespace context.
     * The empty default namespace is written explicitly so a receiver can insert the fragment under a different
     * default namespace.
     *
     * @param element   the element
     * @param normalize whether the texts are normalized
     * @return the content as XML
     */
    public static String encodeStandaloneContent(Element element, boolean normalize) {
        // Leave the default namespace unspecified in the output context so even xmlns="" is written.
        NamespaceStack namespaces = new NamespaceStack(new Namespace[] { Namespace.XML_NAMESPACE });
        return writeContent(copyContent(element, normalize, true), namespaces);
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

    private static List<Content> copyContent(Element element, boolean normalize, boolean standalone) {
        List<Content> content = normalize ? getNormalizedContent(element) : getContent(element);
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
                childCopy.addContent(copyContent(childElement, normalize, standalone));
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
     * Parses XML content and applies the filtering of {@link #getContent(Element)} at every level.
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
            return copyContent(root, false, false);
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
