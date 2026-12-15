package org.mycore.xsonify.serialize.internal.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.Xml2JsonSerializer;
import org.mycore.xsonify.serialize.internal.model.JsonKey.PrefixRule;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

/**
 * Elements or attributes of one type with the same local name in different namespaces keep their prefix: a prefix
 * conflict.
 */
public class PrefixConflictTest {

    private static final String NS = "https://test.com/prefixConflictTest";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("prefixConflictTest.xsd");
    }

    @Test
    public void conflicts() {
        JsonModel model = new JsonModel(xsd, new SerializerSettings());
        JsonType root = model.getType(model.getRoot(new XmlExpandedName("root", NS)).declaration());

        assertEquals(PrefixRule.NONE, root.getChild(new XmlExpandedName("noConflictElement", NS)).key().prefixRule());
        assertEquals(PrefixRule.DOCUMENT_OR_NONE,
            root.getChild(new XmlExpandedName("sameName", "https://test.com/sameName1")).key().prefixRule());
        assertEquals(PrefixRule.DOCUMENT_OR_NONE,
            root.getChild(new XmlExpandedName("sameName", "https://test.com/sameName2")).key().prefixRule());

        assertEquals(PrefixRule.NONE,
            root.getAttribute(new XmlExpandedName("noConflictAttribute", "")).key().prefixRule());
        assertEquals(PrefixRule.SCHEMA,
            root.getAttribute(new XmlExpandedName("sameAttribute", "https://test.com/sameName1")).key().prefixRule());
    }

    @Test
    public void retainsBuiltInAttributePrefix() throws Exception {
        Document xml = new Document(new Element("root", Namespace.getNamespace(NS))
            .setAttribute("lang", "de", Namespace.XML_NAMESPACE));
        assertEquals("de", new Xml2JsonSerializer(xsd, new SerializerSettings())
            .serialize(xml).path("@xml:lang").asText());
    }

}
