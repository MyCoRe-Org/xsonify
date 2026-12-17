package org.mycore.xsonify.xml;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jdom2.Content;
import org.jdom2.Element;
import org.jdom2.Text;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;

/** Compares the XML structure that the serializers preserve. */
public final class XmlEqualityChecker {

    private boolean ignoreOrder;

    private boolean normalizeText;

    private boolean ignoreAdditionalNamespaces;

    private boolean ignoreElementPrefix;

    public XmlEqualityChecker setIgnoreOrder(boolean ignoreOrder) {
        this.ignoreOrder = ignoreOrder;
        return this;
    }

    public XmlEqualityChecker setNormalizeText(boolean normalizeText) {
        this.normalizeText = normalizeText;
        return this;
    }

    public XmlEqualityChecker setIgnoreAdditionalNamespaces(boolean ignoreAdditionalNamespaces) {
        this.ignoreAdditionalNamespaces = ignoreAdditionalNamespaces;
        return this;
    }

    public XmlEqualityChecker setIgnoreElementPrefix(boolean ignoreElementPrefix) {
        this.ignoreElementPrefix = ignoreElementPrefix;
        return this;
    }

    public boolean equals(Element expected, Element actual) {
        return structure(expected).equals(structure(actual));
    }

    public EqualityResult equalsWithResult(Element expected, Element actual) {
        return new EqualityResult(equals(expected, actual), expected, actual);
    }

    private ElementStructure structure(Element element) {
        Map<XmlName, String> attributes = new HashMap<>();
        element.getAttributes().forEach(attribute -> attributes.put(XmlName.of(attribute), attribute.getValue()));

        Map<String, String> namespaces = new HashMap<>();
        if (!ignoreAdditionalNamespaces) {
            element.getAdditionalNamespaces().forEach(namespace ->
                namespaces.put(namespace.getPrefix(), namespace.getURI()));
        }

        List<Object> children = new ArrayList<>();
        for (Content content : XmlContents.getContent(element)) {
            if (content instanceof Element child) {
                children.add(structure(child));
            } else if (content instanceof Text text) {
                String value = normalizeText ? XmlContents.normalize(text.getText()) : text.getText().trim();
                // whitespace only: json2xml writes no text for an empty value
                if (!value.isEmpty()) {
                    children.add(value);
                }
            }
        }

        // A multiset preserves duplicate children when their order is ignored.
        Object content = ignoreOrder
            ? children.stream().collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
            : children;
        return new ElementStructure(XmlExpandedName.of(element), ignoreElementPrefix ? "" : element.getNamespacePrefix(),
            attributes, namespaces, content);
    }

    private record ElementStructure(XmlExpandedName name, String prefix, Map<XmlName, String> attributes,
                                    Map<String, String> namespaces, Object content) {
    }

    public record EqualityResult(boolean isEqual, Element expected, Element actual) {

        public String getDifference() {
            if (isEqual) {
                return "";
            }
            XMLOutputter output = new XMLOutputter(Format.getRawFormat());
            return "XML Elements are not equal!\nExpected:\n" + output.outputString(expected)
                + "\nActual:\n" + output.outputString(actual);
        }
    }
}
