package org.mycore.xsonify.serialize.internal.model;

import java.math.BigDecimal;
import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.Xml2JsonSerializer;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdSimpleTypeDefinition;
import org.mycore.xsonify.xsd.XsdUtil;

public class JsonPrimitiveTest {

    private final static Namespace NS = Namespace.getNamespace("", "https://test.com/jsonPrimitiveTest");

    private final static Map<String, Namespace> NS_MAP = Map.of("", NS);

    @Test
    public void detect() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("jsonPrimitiveTest.xsd");

        // person
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/person/firstName"));
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/person/lastName"));
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/person/age"));
        Assertions.assertEquals(JsonPrimitive.BOOLEAN, detect(xsd, "/person/male"));
        Assertions.assertEquals(JsonPrimitive.BOOLEAN, detect(xsd, "/person/employed"));

        // car
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/car/@color"));
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/car/@wheels"));
        Assertions.assertEquals(JsonPrimitive.BOOLEAN, detect(xsd, "/car/@turbo"));
        Assertions.assertEquals(JsonPrimitive.BOOLEAN, detect(xsd, "/car/@custom"));

        // number: a union with a list member is a string, its value can be one or more numbers
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/number"));

        // integer
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/integer"));

        // unions: the widest primitive of the members
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/booleanOrNumber"));
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/numberOrString"));
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/booleanOrString"));
        Assertions.assertEquals(JsonPrimitive.BOOLEAN, detect(xsd, "/onlyBooleans"));

        // maintitle - simpleContent
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/maintitle"));
    }

    @Test
    public void wildcardAttributeIsText() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("jsonPrimitiveTest.xsd");
        Document xml = new Document(new Element("car", NS).setAttribute("any", "123"));

        Assertions.assertTrue(new Xml2JsonSerializer(xsd, new SerializerSettings())
            .serialize(xml).path("@any").isTextual());
    }

    @Test
    public void integerAndFloatingPoint() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("jsonPrimitiveTest.xsd");
        // derived from xs:positiveInteger
        Assertions.assertTrue(JsonPrimitive.isInteger(type(xsd, "/integer")));
        Assertions.assertTrue(JsonPrimitive.isInteger(type(xsd, "/car/@wheels")));
        Assertions.assertFalse(JsonPrimitive.isInteger(type(xsd, "/person/age")));
        // a union isn't atomic
        Assertions.assertFalse(JsonPrimitive.isInteger(type(xsd, "/number")));
        Assertions.assertFalse(JsonPrimitive.isFloatingPoint(type(xsd, "/number")));
        Assertions.assertFalse(JsonPrimitive.isFloatingPoint(type(xsd, "/person/age")));
        Assertions.assertFalse(JsonPrimitive.isInteger(null));
        Assertions.assertEquals("positiveInteger", JsonPrimitive.builtInName(type(xsd, "/integer")));
    }

    @Test
    public void toJson() {
        Assertions.assertEquals("true", JsonPrimitive.BOOLEAN.toJson(" 1\n").toString());
        Assertions.assertEquals("false", JsonPrimitive.BOOLEAN.toJson("false").toString());
        Assertions.assertEquals("\"yes\"", JsonPrimitive.BOOLEAN.toJson("yes").toString());
        Assertions.assertEquals(new BigDecimal("12.50"), JsonPrimitive.NUMBER.toJson("\t12.50 ").decimalValue());
        // no JSON number: the text unchanged
        Assertions.assertEquals("\" INF\"", JsonPrimitive.NUMBER.toJson(" INF").toString());
        Assertions.assertEquals("\"1 2\"", JsonPrimitive.NUMBER.toJson("1 2").toString());
        Assertions.assertEquals("\" a  b \"", JsonPrimitive.STRING.toJson(" a  b ").toString());

        Assertions.assertEquals("[1,2.5,\"x\"]", JsonPrimitive.NUMBER.toJsonList(" 1\n 2.5\tx ").toString());
        Assertions.assertEquals("[\"a\",\"b\"]", JsonPrimitive.STRING.toJsonList("a  b").toString());
        Assertions.assertEquals("[]", JsonPrimitive.BOOLEAN.toJsonList("  ").toString());
    }

    private static XsdSimpleTypeDefinition type(Xsd xsd, String name) throws Exception {
        XmlPath path = XmlPath.of(name, NS_MAP);
        XsdElementDeclaration element = xsd.resolveDeclarationPath(path).getLast();
        if (path.last().isAttribute()) {
            return xsd.resolveAttributeDeclaration(element, path.last().name()).getType();
        }
        return element.getSimpleContentType();
    }

    private static JsonPrimitive detect(Xsd xsd, String name) throws Exception {
        XmlPath path = XmlPath.of(name, NS_MAP);
        XsdElementDeclaration element = xsd.resolveDeclarationPath(path).getLast();
        if (path.last().isAttribute()) {
            return JsonPrimitive.of(xsd.resolveAttributeDeclaration(element, path.last().name()).getType());
        }
        return JsonPrimitive.of(element.getSimpleContentType());
    }

}
