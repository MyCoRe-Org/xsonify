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
        // the facet, then the attribute: both belong to the attribute
        assertEquals(List.of("cvc-pattern-valid", "cvc-attribute.3"), codes(errors));
        Element title = child(document.getRootElement(), "title");
        for (XsdValidationError error : errors) {
            assertEquals(Target.ATTRIBUTE, error.target());
            assertEquals(title, error.element());
            assertEquals(title.getAttribute("lang"), error.attribute());
        }
        assertEquals(List.of("title", "lang", "toolonglanguage", "language"), errors.get(1).arguments());
        assertTrue(errors.get(1).message().startsWith("cvc-attribute.3: The value 'toolonglanguage' of attribute"),
            errors.get(1).message());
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
        assertEquals(List.of("cvc-pattern-valid", "cvc-type.3.1.3", "cvc-datatype-valid.1.2.1", "cvc-type.3.1.3"),
            codes(errors));
        Element root = document.getRootElement();
        assertEquals(root.getChildren().get(1), errors.get(0).element());
        assertEquals(root.getChildren().get(1), errors.get(1).element());
        assertEquals(child(root, "count"), errors.get(2).element());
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
        assertEquals(List.of("cvc-pattern-valid", "cvc-complex-type.2.2"), codes(errors));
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
        assertEquals(List.of("cvc-datatype-valid.1.2.1", "cvc-elt.4.1", "cvc-pattern-valid", "cvc-attribute.3",
            "cvc-datatype-valid.1.2.1", "cvc-attribute.3"), codes(errors));
        assertEquals(List.of(xsiType, xsiType, title.getAttribute("lang"), title.getAttribute("lang"), xsiType,
            xsiType), errors.stream().map(XsdValidationError::attribute).toList());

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
        assertEquals(List.of("cvc-elt.3.1", "cvc-datatype-valid.1.2.1", "cvc-attribute.3"), codes(errors));
        assertEquals(List.of(root.getAttribute("nil", XSI_NAMESPACE), root.getAttribute("version"),
            root.getAttribute("version")), errors.stream().map(XsdValidationError::attribute).toList());
    }

    @Test
    public void undeclaredPrefix() throws Exception {
        Document document = parse(VALID.replace("<required/>",
            "<required/><qname qname=\"foo:bar\">foo:bar</qname>"));
        Element qname = child(document.getRootElement(), "qname");
        List<XsdValidationError> errors = validator.validate(document);
        assertEquals(List.of("UndeclaredPrefix", "cvc-attribute.3", "UndeclaredPrefix", "cvc-complex-type.2.2"),
            codes(errors));
        assertEquals(List.of("foo:bar", "foo"), errors.getFirst().arguments());
        assertEquals(qname.getAttribute("qname"), errors.get(0).attribute());
        assertEquals(qname.getAttribute("qname"), errors.get(1).attribute());
        assertEquals(Target.TEXT, errors.get(2).target());
        assertEquals(Target.TEXT, errors.get(3).target());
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
        assertEquals(List.of("cvc-id.2", "cvc-attribute.3"), codes(errors));
        Attribute second = attributes.getRootElement().getChildren("item", NS).get(1).getAttribute("id");
        errors.forEach(error -> assertEquals(second, error.attribute()));

        Document texts = parse(VALID.replace("<required/>", "<required/><id>a</id><id>a</id>"));
        errors = validator.validate(texts);
        assertEquals(List.of("cvc-id.2", "cvc-type.3.1.3"), codes(errors));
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
