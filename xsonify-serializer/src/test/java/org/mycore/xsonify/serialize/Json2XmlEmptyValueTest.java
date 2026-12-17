package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.List;

import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.EmptyValueHandling;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The empty values a form leaves when a field is cleared: {@link EmptyValueHandling#OMIT_OPTIONAL} doesn't write
 * them for optional elements and attributes.
 */
public class Json2XmlEmptyValueTest {

    private static final SerializerSettings KEEP = new SerializerSettings();

    private static final SerializerSettings OMIT = SerializerSettings.builder()
        .emptyValueHandling(EmptyValueHandling.OMIT_OPTIONAL)
        .build();

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("emptyValueTest.xsd");
    }

    @Test
    public void keepByDefault() throws Exception {
        assertEquals("<root lang=\"\"><title /><note /></root>", json2xml(KEEP, """
            { "@lang": "", "title": "", "note": "" }"""));
        // null is xsi:nil, which the element doesn't allow
        assertThrows(SerializationException.class, () -> json2xml(KEEP, """
            { "title": "t", "note": null }"""));
    }

    /**
     * An empty array is no element, with either setting: a form leaves it when the last item is removed.
     */
    @Test
    public void emptyArray() throws Exception {
        assertEquals("<root><title>t</title></root>", json2xml(KEEP, """
            { "title": "t", "name": [] }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "name": [] }"""));
    }

    @Test
    public void optionalValues() throws Exception {
        // the required title is kept
        assertEquals("<root><title /></root>", json2xml(OMIT, """
            { "@lang": "", "title": "", "note": "" }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "note": null }"""));
    }

    @Test
    public void emptyObjects() throws Exception {
        // an empty item of an array, an object with only empty children and attributes
        assertEquals("<root><title>t</title><name id=\"1\"><namePart>x</namePart></name></root>", json2xml(OMIT, """
            { "title": "t", "name": [
                { "@id": "", "@type": "", "namePart": [""] },
                { "@id": "1", "@type": "", "namePart": ["", "x"] },
                {} ] }"""));
        // emptiness propagates to the parent, also from a required child
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "wrapper": { "name": [ { "namePart": [""] } ] } }"""));
        // an optional fixed attribute is a flag the JSON sets
        assertEquals("<root><title>t</title><name kind=\"simple\" /></root>", json2xml(OMIT, """
            { "title": "t", "name": [ { "@kind": "simple" } ] }"""));
        // a fixed attribute json2xml restores isn't content
        SerializerSettings omitFixed = OMIT.toBuilder()
            .fixedAttributeHandling(SerializerSettings.FixedAttributeHandling.OMIT_IN_JSON)
            .build();
        assertEquals("<root><title>t</title></root>", json2xml(omitFixed, """
            { "title": "t", "name": [ {} ] }"""));
        // OMIT_FULLY restores nothing: a fixed attribute the JSON sets is a flag
        SerializerSettings omitFully = OMIT.toBuilder()
            .fixedAttributeHandling(SerializerSettings.FixedAttributeHandling.OMIT_FULLY)
            .build();
        assertEquals("<root><title>t</title><name kind=\"simple\" /></root>", json2xml(omitFully, """
            { "title": "t", "name": [ { "@kind": "simple" } ] }"""));
        // a required attribute is kept with an empty value, if the element has content
        assertEquals("<root><title>t</title><name id=\"\"><namePart>x</namePart></name></root>",
            json2xml(OMIT, """
                { "title": "t", "name": [ { "@id": "", "namePart": ["x"] } ] }"""));
    }

    @Test
    public void requiredElements() throws Exception {
        // null of a required element which isn't nillable: an empty element, like ""
        assertEquals("<root><title /></root>", json2xml(OMIT, """
            { "title": null }"""));
        // a required repeatable element: an empty item is left out if another one remains
        assertEquals("<root><title>t</title><wrapper><name id=\"1\"><namePart>x</namePart></name></wrapper></root>",
            json2xml(OMIT, """
                { "title": "t", "wrapper": { "name": [ { "@id": "1", "namePart": ["x"] }, {} ] } }"""));
        // the selected element of a required choice is kept, unless another one is selected
        assertEquals("<choiceRoot><y /></choiceRoot>", json2xml(OMIT, "choiceRoot", """
            { "y": "", "z": "" }"""));
        assertEquals("<choiceRoot><x>1</x></choiceRoot>", json2xml(OMIT, "choiceRoot", """
            { "y": "", "x": "1" }"""));
    }

    @Test
    public void requiredChoices() throws Exception {
        // a form sends every field empty: one element of each required choice is kept
        assertEquals("<two><b /><d /></two>", json2xml(OMIT, "two", """
            { "a": "", "b": "", "c": "", "d": "" }"""));
        assertEquals("<two><a>1</a><d /></two>", json2xml(OMIT, "two", """
            { "a": "1", "b": "", "c": "", "d": "" }"""));
        assertEquals("<two><b /><c>1</c></two>", json2xml(OMIT, "two", """
            { "a": "", "b": "", "c": "1", "d": "" }"""));
        // keys in reverse order: all together have no valid order, so the selection follows the content model
        assertEquals("<two><a /><c /></two>", json2xml(OMIT, "two", """
            { "d": "", "c": "", "b": "", "a": "" }"""));
    }

    @Test
    public void requiredByContentModel() throws Exception {
        // the required shape of an xs:all group, as a member of its substitution group
        assertEquals("<allRoot><n>1</n><circle /></allRoot>", json2xml(OMIT, "allRoot", """
            { "n": "1", "circle": "" }"""));
        // a minimum above the counted occurrences
        String forty = "{ \"a\": [" + String.join(", ", Collections.nCopies(40, "\"\"")) + "] }";
        assertEquals("<forty>" + "<a />".repeat(40) + "</forty>", json2xml(OMIT, "forty", forty));
    }

    @Test
    public void nulls() throws Exception {
        // a cleared attribute: an empty value, with both settings
        assertEquals("<root lang=\"\"><title>t</title></root>", json2xml(KEEP, """
            { "@lang": null, "title": "t" }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "@lang": null, "title": "t" }"""));
        // cleared mixed content
        assertEquals("<root><title>t</title><abstract /></root>", json2xml(KEEP, """
            { "title": "t", "abstract": { "$content": null } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "abstract": { "$content": null } }"""));
        assertEquals("<root><title>t</title><abstract>x</abstract></root>", json2xml(OMIT, """
            { "title": "t", "abstract": { "$content": [null, "x"] } }"""));
        // a cleared flag: an element of a type with empty content
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "flag": null }"""));
        // a null item of a list
        assertEquals("<root><title>t</title><keywords>a b</keywords></root>", json2xml(KEEP, """
            { "title": "t", "keywords": ["a", null, "b"] }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "keywords": [null, ""] }"""));
    }

    @Test
    public void orderKey() throws Exception {
        // the order key counts the empty children: they are left out after it is applied
        assertEquals("<root><title>t</title><items><b>y</b><a>x</a></items></root>", json2xml(OMIT, """
            { "title": "t", "items": { "a": ["", "x"], "b": ["y"], "$order": ["a", "b", "a"] } }"""));
        // the children aren't sorted again: an empty child is kept if the order needs it
        assertEquals("<pairs><a /><b>1</b><a>2</a><b>3</b></pairs>", json2xml(OMIT, "pairs", """
            { "a": ["", "2"], "b": ["1", "3"], "$order": ["a", "b", "a", "b"] }"""));
        assertEquals("<pairs><a>0</a><b>1</b><a>2</a><b>3</b></pairs>", json2xml(OMIT, "pairs", """
            { "a": ["0", "", "2"], "b": ["1", "3"], "$order": ["a", "b", "a", "a", "b"] }"""));
        // the required a only fits before b: not the last one is kept
        assertEquals("<pairs><a /><b>1</b></pairs>", json2xml(OMIT, "pairs", """
            { "a": ["", ""], "b": ["1"], "$order": ["a", "b", "a"] }"""));
    }

    /**
     * Without a child order, it can't be determined which empty children can be left out: they are kept.
     */
    @Test
    public void noChildOrder() throws Exception {
        assertNull(xsd.getGlobalElementDeclaration(new XmlExpandedName("huge", "")).getChildOrder());
        assertEquals("<huge><x /><z>1</z></huge>", json2xml(OMIT, "huge", """
            { "x": "", "z": ["1"] }"""));
    }

    @Test
    public void listsAndMixedContent() throws Exception {
        // a list of empty items
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "keywords": ["", ""] }"""));
        assertEquals("<root><title>t</title><keywords>a b</keywords></root>", json2xml(OMIT, """
            { "title": "t", "keywords": ["a", "", "b"] }"""));
        // mixed content as a string: its elements are content
        SerializerSettings string = OMIT.toBuilder()
            .mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .build();
        assertEquals("<root><title>t</title><abstract><b>important</b></abstract></root>", json2xml(string, """
            { "title": "t", "abstract": { "$content": "<b>important</b>" } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(string, """
            { "title": "t", "abstract": { "$content": "" } }"""));
        // whitespace only, e.g. the line break a cleared text editor leaves behind
        assertEquals("<root><title>t</title></root>", json2xml(string, """
            { "title": "t", "abstract": { "$content": "\\n" } }"""));
        assertEquals("<root><title>t</title><abstract><b /></abstract></root>", json2xml(string, """
            { "title": "t", "abstract": { "$content": "\\n<b/>\\n" } }""").replaceAll("[\r\n]", ""));
        // mixed content as JSON
        assertEquals("<root><title>t</title><abstract>x<b /></abstract></root>", json2xml(OMIT, """
            { "title": "t", "abstract": { "$content": ["x", { "$name": "b", "$content": [] }] } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "abstract": { "$content": [""] } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "abstract": { "$content": [" ", "\\n"] } }"""));
    }

    @Test
    public void notEmpty() throws Exception {
        // an element of a type with empty content
        assertEquals("<root><title>t</title><flag /></root>", json2xml(OMIT, """
            { "title": "t", "flag": {} }"""));
        // nil of a nillable element
        assertEquals("<root><title>t</title><nilled xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
            + "xsi:nil=\"true\" /></root>", json2xml(OMIT, """
                { "title": "t", "nilled": null }"""));
    }

    @Test
    public void xsiAttributes() throws Exception {
        // a cleared xsi:nil isn't written: an empty value is invalid
        assertEquals("<root><title>t</title><nilled>x</nilled></root>", json2xml(OMIT, """
            { "title": "t", "nilled": { "@xsi:nil": "", "$": "x" } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "nilled": { "@xsi:nil": null } }"""));
        // xsi:nil="false" isn't content, e.g. of an unchecked box
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "nilled": { "@xsi:nil": false, "$": "" } }"""));
        assertEquals("<root><title>t</title></root>", json2xml(OMIT, """
            { "title": "t", "nilled": { "@xsi:nil": "0" } }"""));
        assertEquals("<root><title>t</title><nilled xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
            + "xsi:nil=\"false\">x</nilled></root>", json2xml(OMIT, """
                { "title": "t", "nilled": { "@xsi:nil": false, "$": "x" } }"""));
    }

    private static String json2xml(SerializerSettings settings, String json) throws Exception {
        return json2xml(settings, "root", json);
    }

    private static String json2xml(SerializerSettings settings, String root, String json) throws Exception {
        ObjectNode jsonObject = (ObjectNode) new ObjectMapper().readTree(json);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootName(new XmlName(root, Namespace.NO_NAMESPACE), List.of()));
        Element element = json2xml.serialize(jsonObject).getRootElement();
        return new XMLOutputter(Format.getRawFormat().setOmitDeclaration(true)).outputString(element);
    }

}
