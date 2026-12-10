package org.mycore.xsonify.xml;

import java.io.StringReader;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test cases for {@link XmlEqualityChecker}.
 */
public class XmlEqualityCheckerTest {

    /**
     * Verifies that the {@code ignoreOrder} flag works as expected using nodes extracted from the test XML file.
     */
    @Test
    public void ignoreOrder() throws Exception {
        Element root = new SAXBuilder().build(XmlEqualityCheckerTest.class.getResource("/equalityCheckerTest.xml"))
            .getRootElement();

        Element test1 = root.getChild("test1").getChild("a");
        Element test2 = root.getChild("test2").getChild("a");
        Element test3 = root.getChild("test3").getChild("a");
        Element test4 = root.getChild("test4").getChild("a");
        Element test5 = root.getChild("test5").getChild("a");

        XmlEqualityChecker equalityChecker = new XmlEqualityChecker()
            .setIgnoreOrder(true);

        Assertions.assertTrue(equalityChecker.equals(test1, test2));
        Assertions.assertFalse(equalityChecker.equals(test1, test3));
        Assertions.assertTrue(equalityChecker.equals(test4, test5));
    }

    /**
     * Tests that when order is significant (the default behavior), elements with children in different orders are not equal.
     */
    @Test
    public void orderSensitiveComparison() throws Exception {
        String xml1 = "<root><a><child1/><child2/></a></root>";
        String xml2 = "<root><a><child2/><child1/></a></root>";

        Document doc1 = parse(xml1);
        Document doc2 = parse(xml2);

        Element e1 = doc1.getRootElement();
        Element e2 = doc2.getRootElement();

        // By default, order is significant.
        XmlEqualityChecker checker = new XmlEqualityChecker();
        Assertions.assertFalse(checker.equals(e1, e2));

        // When order is ignored, the elements should be considered equal.
        checker.setIgnoreOrder(true);
        Assertions.assertTrue(checker.equals(e1, e2));
    }

    /**
     * Tests that text nodes are compared correctly when text normalization is enabled.
     * Without normalization, differences in whitespace can cause inequality.
     */
    @Test
    public void normalizeTextComparison() throws Exception {
        String xml1 = "<root>  some   text  </root>";
        String xml2 = "<root>some text</root>";

        Document doc1 = parse(xml1);
        Document doc2 = parse(xml2);

        Element e1 = doc1.getRootElement();
        Element e2 = doc2.getRootElement();

        // Without normalization, whitespace differences cause inequality.
        XmlEqualityChecker checker = new XmlEqualityChecker();
        Assertions.assertFalse(checker.equals(e1, e2));

        // With normalization enabled, the elements should be considered equal.
        checker.setNormalizeText(true);
        Assertions.assertTrue(checker.equals(e1, e2));
    }

    /**
     * Tests that extra namespace declarations are handled correctly.
     * When ignoring additional namespaces, elements with extra declarations are considered equal.
     */
    @Test
    public void ignoreAdditionalNamespacesComparison() throws Exception {
        String xmlWithNamespace = "<root xmlns:ns=\"http://example.com\"><a><child>text</child></a></root>";
        String xmlWithoutNamespace = "<root><a><child>text</child></a></root>";

        Document doc1 = parse(xmlWithNamespace);
        Document doc2 = parse(xmlWithoutNamespace);

        Element e1 = doc1.getRootElement();
        Element e2 = doc2.getRootElement();

        // Without ignoring additional namespaces, the extra namespace makes the XML elements different.
        XmlEqualityChecker checker = new XmlEqualityChecker();
        Assertions.assertFalse(checker.equals(e1, e2));

        // With ignoring additional namespaces enabled, the extra namespace is not considered.
        checker.setIgnoreAdditionalNamespaces(true);
        Assertions.assertTrue(checker.equals(e1, e2));
    }

    /**
     * Tests that elements with different prefixes are compared correctly.
     * When ignoring element prefixes, elements with different prefixes but the same expanded name should be equal.
     */
    @Test
    public void ignoreElementPrefixComparison() throws Exception {
        String xml1 = "<ns1:root xmlns:ns1=\"http://example.com\"><a>text</a></ns1:root>";
        String xml2 = "<ns2:root xmlns:ns2=\"http://example.com\"><a>text</a></ns2:root>";

        Document doc1 = parse(xml1);
        Document doc2 = parse(xml2);

        Element root1 = doc1.getRootElement();
        Element root2 = doc2.getRootElement();

        // Without ignoring the element prefix, the differing prefixes should result in inequality.
        XmlEqualityChecker checker = new XmlEqualityChecker();
        Assertions.assertFalse(checker.equals(root1, root2));

        // When element prefixes are ignored, the elements are considered equal.
        checker.setIgnoreElementPrefix(true);
        Assertions.assertTrue(checker.equals(root1, root2));
    }

    /**
     * Tests the detailed equality result when XML elements are different.
     * Verifies that the result contains a difference description.
     */
    @Test
    public void equalsWithResultDifferences() throws Exception {
        String xml1 = "<root><a><child>value1</child></a></root>";
        String xml2 = "<root><a><child>value2</child></a></root>";

        Document doc1 = parse(xml1);
        Document doc2 = parse(xml2);

        Element e1 = doc1.getRootElement();
        Element e2 = doc2.getRootElement();

        // Use ignoreOrder flag so that order does not affect the result.
        XmlEqualityChecker checker = new XmlEqualityChecker().setIgnoreOrder(true);
        XmlEqualityChecker.EqualityResult result = checker.equalsWithResult(e1, e2);

        // They should not be equal.
        Assertions.assertFalse(result.isEqual());
        // The difference description should contain the expected message.
        Assertions.assertTrue(result.getDifference().contains("XML Elements are not equal!"));
    }

    /**
     * Comments and whitespace-only text are not content, text around a comment is one text.
     */
    @Test
    public void ignoresCommentsAndFormatting() throws Exception {
        Element e1 = parse("<root>\n  <a>x<!-- c -->y</a>\n  <?pi data?>\n</root>").getRootElement();
        Element e2 = parse("<root><a>xy</a></root>").getRootElement();

        Assertions.assertTrue(new XmlEqualityChecker().equals(e1, e2));
    }

    @Test
    public void distinguishesTextWithTheSameHash() {
        Element expected = new Element("root").setText("Aa");
        Element actual = new Element("root").setText("BB");

        Assertions.assertFalse(new XmlEqualityChecker().equals(expected, actual));
    }

    @Test
    public void comparesAttributeNamespacesEvenWhenThePrefixMatches() throws Exception {
        Element expected = parse("<root xmlns:a='urn:expected' a:name='value'/>").getRootElement();
        Element actual = parse("<root xmlns:a='urn:actual' a:name='value'/>").getRootElement();

        Assertions.assertFalse(new XmlEqualityChecker().setIgnoreAdditionalNamespaces(true).equals(expected, actual));
    }

    private static Document parse(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml));
    }

}
