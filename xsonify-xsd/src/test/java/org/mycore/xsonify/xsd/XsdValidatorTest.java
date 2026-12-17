package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.time.Duration;
import java.util.List;

import org.jdom2.Attribute;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xsd.XsdValidationError.Target;

public class XsdValidatorTest {

    private static final String VALID = """
        <root xmlns="https://test.com/validator" version="1">
          <code>abc</code><code>def</code><title lang="de">ttt</title><count>3</count><required/>
        </root>""";

    private static final Namespace NS = Namespace.getNamespace("https://test.com/validator");

    private static final Namespace XSI_NAMESPACE
        = Namespace.getNamespace("xsi", "http://www.w3.org/2001/XMLSchema-instance");

    private static final String XSI = "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"";

    private static XsdValidator validator;

    @BeforeAll
    public static void loadXsd() throws Exception {
        validator = new XsdValidator(XsdUtil.getXsdFromResource("validatorTest.xsd"));
    }

    @Test
    public void valid() throws Exception {
        assertEquals(List.of(), validator.validate(parse(VALID)));
    }

    @Test
    public void invalidAttributeValue() throws Exception {
        Document document = parse(VALID.replace("lang=\"de\"", "lang=\"toolonglanguage\""));
        List<XsdValidationError> errors = validator.validate(document);
        // the facet; cvc-attribute.3, which follows it without the reason, is left out
        assertEquals(List.of("cvc-pattern-valid"), codes(errors));
        Element title = child(document.getRootElement(), "title");
        XsdValidationError error = errors.getFirst();
        assertEquals(Target.ATTRIBUTE, error.target());
        assertEquals(title, error.element());
        assertEquals(title.getAttribute("lang"), error.attribute());
        assertEquals("toolonglanguage", error.arguments().getFirst());
        assertEquals("language", error.arguments().getLast());
        assertTrue(error.message().startsWith("cvc-pattern-valid: Value 'toolonglanguage'"), error.message());
    }

    @Test
    public void invalidUnionValue() throws Exception {
        // like xml:lang="de de"
        Document document = parse(VALID.replace("version=\"1\"", "version=\"1\" language=\"de de\""));
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("cvc-datatype-valid.1.2.3"), codes(errors));
        assertEquals(document.getRootElement().getAttribute("language"), errors.getFirst().attribute());
    }

    @Test
    public void followUpWithoutValueError() throws Exception {
        // a child in simple content: cvc-complex-type.2.2 isn't preceded by an error of the value, so it is kept;
        // the value (the empty text after the child) fails the pattern, the cvc-complex-type.2.2 after it is left out
        Document document = parse(VALID.replace(">ttt<", ">ttt<required/><"));
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("cvc-complex-type.2.2", "cvc-pattern-valid"), codes(errors));
        assertEquals(List.of("title"), errors.getFirst().arguments());
        assertEquals(List.of("", "[a-z]{3}", "code"), errors.getLast().arguments());
    }

    @Test
    public void attributes() throws Exception {
        Document document = parse(VALID.replace("version=\"1\"", "kind=\"other\" unknown=\"x\""));
        Element root = document.getRootElement();
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(3, errors.size(), errors::toString);
        // a fixed value
        XsdValidationError fixed = error(errors, "cvc-complex-type.3.1");
        assertEquals(Target.ATTRIBUTE, fixed.target());
        assertEquals(root.getAttribute("kind"), fixed.attribute());
        // not allowed
        XsdValidationError unknown = error(errors, "cvc-complex-type.3.2.2");
        assertEquals(root.getAttribute("unknown"), unknown.attribute());
        // missing: the element
        XsdValidationError missing = error(errors, "cvc-complex-type.4");
        assertEquals(Target.ELEMENT, missing.target());
        assertEquals(root, missing.element());
        assertNull(missing.attribute());
        assertEquals("version", missing.arguments().get(1));
    }

    @Test
    public void namespacedAttribute() throws Exception {
        Document document = parse(VALID.replace("version=\"1\"",
            "version=\"1\" xmlns:xl=\"http://www.w3.org/1999/xlink\" xl:href=\"http://a b\" xl:other=\"x\""));
        List<XsdValidationError> errors = validator.validate(document);
        Element root = document.getRootElement();
        assertTrue(errors.stream().anyMatch(error -> error.target() == Target.ATTRIBUTE
            && error.attribute() == root.getAttribute("other", root.getNamespace("xl"))), errors::toString);
    }

    @Test
    public void invalidText() throws Exception {
        Document document = parse(VALID.replace("<code>def</code>", "<code>ABCD</code>")
            .replace("<count>3</count>", "<count>three</count>"));
        List<XsdValidationError> errors = validator.validate(document);
        // one error for each value: cvc-type.3.1.3 follows without the reason
        assertEquals(List.of("cvc-pattern-valid", "cvc-datatype-valid.1.2.1"), codes(errors));
        Element root = document.getRootElement();
        assertEquals(root.getChildren().get(1), errors.get(0).element());
        assertEquals(child(root, "count"), errors.get(1).element());
        errors.forEach(error -> assertEquals(Target.TEXT, error.target()));
    }

    @Test
    public void content() throws Exception {
        // an element where it isn't allowed: the element; a missing child: the parent
        Document document = parse(VALID.replace("<count>3</count>", "<unknown/>").replace("<required/>", ""));
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("cvc-complex-type.2.4.a"), codes(errors));
        assertEquals(child(document.getRootElement(), "unknown"), errors.getFirst().element());
        assertEquals(Target.ELEMENT, errors.getFirst().target());

        Document incomplete = parse(VALID.replace("<required/>", ""));
        errors = validator.validate(incomplete);
        assertEquals(List.of("cvc-complex-type.2.4.b"), codes(errors));
        assertEquals(incomplete.getRootElement(), errors.getFirst().element());
    }

    @Test
    public void simpleContentText() throws Exception {
        // the text of an element with attributes: Xerces names the element, not the text
        Document document = parse(VALID.replace(">ttt<", ">TTTT<"));
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("cvc-pattern-valid"), codes(errors));
        errors.forEach(error -> assertEquals(Target.TEXT, error.target()));
    }

    @Test
    public void xsiAttributes() throws Exception {
        // Xerces checks xsi:type before the other attributes: its errors don't go to the next invalid attribute
        Document document = parse(VALID.replace("lang=\"de\"", "lang=\"toolonglanguage\" xsi:type=\"1x\" "
            + XSI));
        Element title = child(document.getRootElement(), "title");
        Attribute xsiType = title.getAttribute("type", XSI_NAMESPACE);
        List<XsdValidationError> errors = validator.validate(document);
        // Xerces checks xsi:type twice: its error is reported once
        assertEquals(List.of("cvc-datatype-valid.1.2.1", "cvc-pattern-valid"), codes(errors));
        assertEquals(List.of(xsiType, title.getAttribute("lang")),
            errors.stream().map(XsdValidationError::attribute).toList());

        assertXsiAttribute("<simple xsi:type=\"unknown\" " + XSI + ">abc</simple>", "type", "cvc-elt.4.2");
        assertXsiAttribute("<simple xsi:type=\"foo:bar\" " + XSI + ">abc</simple>", "type", "UndeclaredPrefix");
        assertXsiAttribute("<simple xsi:nil=\"true\" " + XSI + "/>", "nil", "cvc-elt.3.1");
        // at the end of the element
        assertXsiAttribute("<nillable xsi:nil=\"true\" " + XSI + ">x</nillable>", "nil", "cvc-elt.3.2.1");
    }

    @Test
    public void valueAfterXsiError() throws Exception {
        // the value of xsi:nil, but the error of another attribute
        Document document = parse(VALID.replace("version=\"1\"", "version=\"true\" xsi:nil=\"true\" " + XSI));
        Element root = document.getRootElement();
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("cvc-elt.3.1", "cvc-datatype-valid.1.2.1"), codes(errors));
        assertEquals(List.of(root.getAttribute("nil", XSI_NAMESPACE), root.getAttribute("version")),
            errors.stream().map(XsdValidationError::attribute).toList());
    }

    @Test
    public void undeclaredEntity() throws Exception {
        Document document = parse(VALID.replace("<required/>",
            "<required/><entity entity=\"foo\">foo</entity>"));
        Element entity = child(document.getRootElement(), "entity");
        List<XsdValidationError> errors = validator.validate(document);
        // of the attribute and of the text, each once
        assertEquals(List.of("UndeclaredEntity", "UndeclaredEntity"), codes(errors));
        assertEquals(entity.getAttribute("entity"), errors.getFirst().attribute());
        assertEquals(Target.TEXT, errors.getLast().target());
        assertEquals(entity, errors.getLast().element());
    }

    @Test
    public void undeclaredPrefix() throws Exception {
        Document document = parse(VALID.replace("<required/>",
            "<required/><qname qname=\"foo:bar\">foo:bar</qname>"));
        Element qname = child(document.getRootElement(), "qname");
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("UndeclaredPrefix", "UndeclaredPrefix"), codes(errors));
        assertEquals(List.of("foo:bar", "foo"), errors.getFirst().arguments());
        assertEquals(qname.getAttribute("qname"), errors.get(0).attribute());
        assertEquals(Target.TEXT, errors.get(1).target());
    }

    private static void assertXsiAttribute(String element, String xsiName, String code) throws Exception {
        Document document = parse(VALID.replace("<required/>", "<required/>" + element));
        Element last = document.getRootElement().getChildren().getLast();
        XsdValidationError error = error(validator.validate(document), code);
        assertEquals(Target.ATTRIBUTE, error.target());
        assertEquals(last.getAttribute(xsiName, XSI_NAMESPACE), error.attribute());
    }

    @Test
    public void attributeOfSimpleType() throws Exception {
        Document document = parse(VALID.replace("<required/>", "<required/><simple foo=\"x\">abc</simple>"));
        XsdValidationError error = error(validator.validate(document), "cvc-type.3.1.1");
        assertEquals(child(document.getRootElement(), "simple").getAttribute("foo"), error.attribute());
    }

    @Test
    public void duplicateId() throws Exception {
        Document attributes = parse(VALID.replace("<required/>", "<required/><item id=\"a\"/><item id=\"a\"/>"));
        List<XsdValidationError> errors = validator.validate(attributes);
        assertEquals(List.of("cvc-id.2"), codes(errors));
        Attribute second = attributes.getRootElement().getChildren("item", NS).get(1).getAttribute("id");
        errors.forEach(error -> assertEquals(second, error.attribute()));

        Document texts = parse(VALID.replace("<required/>", "<required/><id>a</id><id>a</id>"));
        errors = validator.validate(texts);
        assertEquals(List.of("cvc-id.2"), codes(errors));
        Element secondText = texts.getRootElement().getChildren("id", NS).get(1);
        errors.forEach(error -> assertEquals(secondText, error.element()));
        errors.forEach(error -> assertEquals(Target.TEXT, error.target()));
    }

    @Test
    public void missingIdOfReference() throws Exception {
        // Xerces checks the references at the end: the root
        Document document = parse(VALID.replace("<required/>", "<required/><item ref=\"missing\"/>"));
        XsdValidationError error = error(validator.validate(document), "cvc-id.1");
        assertEquals(document.getRootElement(), error.element());
        assertEquals(Target.ELEMENT, error.target());
    }

    @Test
    public void emptyContent() throws Exception {
        Document text = parse(VALID.replace("<required/>", "<required/><empty>x</empty>"));
        assertEquals(Target.TEXT, error(validator.validate(text), "cvc-complex-type.2.1").target());
        Document child = parse(VALID.replace("<required/>", "<required/><empty><required/></empty>"));
        XsdValidationError error = error(validator.validate(child), "cvc-complex-type.2.1");
        assertEquals(Target.ELEMENT, error.target());
        assertEquals(child(child.getRootElement(), "empty"), error.element());
    }

    @Test
    public void unknownRoot() throws Exception {
        List<XsdValidationError> errors = validator.validate(parse("<other xmlns=\"https://test.com/validator\"/>"));
        assertEquals(List.of("cvc-elt.1.a"), codes(errors));
    }

    @Test
    public void schemaLocationIgnored() throws Exception {
        // nothing is loaded: an address nobody answers
        Document document = parse(VALID.replace("version=\"1\"", "version=\"1\" "
            + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
            + "xsi:schemaLocation=\"https://test.com/validator http://192.0.2.1/validatorTest.xsd\""));
        assertTimeoutPreemptively(Duration.ofSeconds(2),
            () -> assertEquals(List.of(), validator.validate(document)));
    }

    private static Document parse(String xml) throws Exception {
        return new SAXBuilder().build(new StringReader(xml));
    }

    private static Element child(Element parent, String name) {
        return parent.getChild(name, parent.getNamespace());
    }

    private static List<String> codes(List<XsdValidationError> errors) {
        return errors.stream().map(XsdValidationError::code).toList();
    }

    private static XsdValidationError error(List<XsdValidationError> errors, String code) {
        return errors.stream().filter(error -> error.code().equals(code)).findFirst()
            .orElseThrow(() -> new AssertionError("no " + code + " in " + errors));
    }

}
