package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * JSON without the order key, e.g. edited by a form which appends a new key: json2xml writes the children in the
 * order of the content model if the JSON order is invalid, and keeps a valid JSON order.
 */
public class Json2XmlChildOrderTest {

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("childOrderTest.xsd");
    }

    @Test
    public void sequence() throws Exception {
        assertEquals("<sequence><a>1</a><b>2</b><c>3</c><c>4</c></sequence>",
            json2xml("sequence", """
                { "a": "1", "c": ["3", "4"], "b": "2" }"""));
        assertEquals("<sequence><a>1</a><b>2</b><c>3</c></sequence>",
            json2xml("sequence", """
                { "c": ["3"], "b": "2", "a": "1" }"""));
    }

    @Test
    public void choiceInSequence() throws Exception {
        assertEquals("<nested><a>1</a><c>2</c><d>3</d></nested>",
            json2xml("nested", """
                { "d": "3", "c": "2", "a": "1" }"""));
    }

    @Test
    public void validOrderIsKept() throws Exception {
        assertEquals("<unboundedChoice><c>1</c><a>2</a><b>3</b></unboundedChoice>",
            json2xml("unboundedChoice", """
                { "c": ["1"], "a": ["2"], "b": ["3"] }"""));
        assertEquals("<choiceOfSequences><c>1</c><d>2</d><a>3</a><b>4</b></choiceOfSequences>",
            json2xml("choiceOfSequences", """
                { "c": ["1"], "d": ["2"], "a": ["3"], "b": ["4"] }"""));
    }

    @Test
    public void incomplete() throws Exception {
        // a form draft with missing required children (a; b or c): sorted into the order valid once they are added
        assertEquals("<sequence><b>2</b><c>3</c></sequence>",
            json2xml("sequence", """
                { "c": ["3"], "b": "2" }"""));
        assertEquals("<nested><a>1</a><d>3</d></nested>",
            json2xml("nested", """
                { "d": "3", "a": "1" }"""));
    }

    @Test
    public void unfixableOrderIsKept() throws Exception {
        // b and c are a choice: no order is valid, not even with missing children, so the JSON order is kept
        assertEquals("<nested><d>4</d><c>3</c><b>2</b><a>1</a></nested>",
            json2xml("nested", """
                { "d": "4", "c": "3", "b": "2", "a": "1" }"""));
    }

    @Test
    public void orderKeyWins() throws Exception {
        // the order key is applied leniently, the content model isn't checked
        assertEquals("<unboundedChoice><a>1</a><b>2</b><a>3</a></unboundedChoice>",
            json2xml("unboundedChoice", """
                { "a": ["1", "3"], "b": ["2"], "$order": ["a", "b", "a"] }"""));
    }

    private static String json2xml(String root, String json) throws Exception {
        ObjectNode jsonObject = (ObjectNode) new ObjectMapper().readTree(json);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd,
            Json2XmlSerializer.Options.withRootName(new XmlName(root, Namespace.NO_NAMESPACE), List.of()));
        Element element = json2xml.serialize(jsonObject).getRootElement();
        return new XMLOutputter(Format.getRawFormat().setOmitDeclaration(true)).outputString(element);
    }

}
