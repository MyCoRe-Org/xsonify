package org.mycore.xsonify.serialize.detector;

import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.Xml2JsonSerializer;
import org.mycore.xsonify.serialize.detector.XsdJsonPrimitiveDetector.JsonPrimitive;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

public class XsdJsonPrimitiveDetectorTest {

    private final static Namespace NS = Namespace.getNamespace("", "https://test.com/jsonPrimitiveDetectorTest");

    private final static Map<String, Namespace> NS_MAP = Map.of("", NS);

    @Test
    public void detect() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("jsonPrimitiveDetectorTest.xsd");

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

        // number
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/number"));

        // integer
        Assertions.assertEquals(JsonPrimitive.NUMBER, detect(xsd, "/integer"));

        // maintitle - simpleContent
        Assertions.assertEquals(JsonPrimitive.STRING, detect(xsd, "/maintitle"));
    }

    @Test
    public void wildcardAttributeIsText() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("jsonPrimitiveDetectorTest.xsd");
        Document xml = new Document(new Element("car", NS).setAttribute("any", "123"));

        Assertions.assertTrue(new Xml2JsonSerializer(xsd, new SerializerSettings())
            .serialize(xml).path("@any").isTextual());
    }

    private static JsonPrimitive detect(Xsd xsd, String name) throws Exception {
        XmlPath path = XmlPath.of(name, NS_MAP);
        XsdElementDeclaration element = xsd.resolveDeclarationPath(path).getLast();
        if (path.last().isAttribute()) {
            return XsdJsonPrimitiveDetector.detect(xsd.resolveAttributeDeclaration(element, path.last().name()));
        }
        return XsdJsonPrimitiveDetector.detect(element);
    }

}
