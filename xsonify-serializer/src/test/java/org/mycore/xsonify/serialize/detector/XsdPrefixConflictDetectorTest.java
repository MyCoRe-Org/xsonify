package org.mycore.xsonify.serialize.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.Xml2JsonSerializer;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

public class XsdPrefixConflictDetectorTest {

    private static final String NS = "https://test.com/prefixConflictDetectorTest";

    private static final XmlExpandedName ROOT = new XmlExpandedName("root", NS);

    private static final Set<XmlExpandedName> SAME_NAMES = Set.of(
        new XmlExpandedName("sameName", "https://test.com/sameName1"),
        new XmlExpandedName("sameName", "https://test.com/sameName2"));

    private static final Set<XmlExpandedName> SAME_ATTRIBUTES = Set.of(
        new XmlExpandedName("sameAttribute", "https://test.com/sameName1"),
        new XmlExpandedName("sameAttribute", "https://test.com/sameName2"));

    @Test
    public void conflicts() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("prefixConflictDetectorTest.xsd");
        XsdPrefixConflictDetector detector = new XsdPrefixConflictDetector(xsd);
        XsdElementDeclaration root = xsd.getGlobalElementDeclaration(ROOT);

        assertEquals(Map.of(root, Map.of("sameName", SAME_NAMES)), detector.getElementNameConflicts());
        assertEquals(Map.of(root, Map.of("sameAttribute", SAME_ATTRIBUTES)), detector.getAttributeNameConflicts());
    }

    @Test
    public void detect() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("prefixConflictDetectorTest.xsd");
        XsdPrefixConflictDetector detector = new XsdPrefixConflictDetector(xsd);
        XsdElementDeclaration root = xsd.getGlobalElementDeclaration(ROOT);
        Namespace sn1 = Namespace.getNamespace("sn1", "https://test.com/sameName1");
        Namespace sn2 = Namespace.getNamespace("sn2", "https://test.com/sameName2");

        assertFalse(detector.hasElementConflict(null, root));
        assertFalse(detector.hasElementConflict(root,
            xsd.resolveChildDeclaration(root, new XmlName("noConflictElement", Namespace.getNamespace(NS)))));
        assertTrue(detector.hasElementConflict(root, xsd.resolveChildDeclaration(root, new XmlName("sameName", sn1))));
        assertTrue(detector.hasElementConflict(root, xsd.resolveChildDeclaration(root, new XmlName("sameName", sn2))));
        assertFalse(detector.hasAttributeConflict(root,
            xsd.resolveAttributeDeclaration(root, new XmlName("noConflictAttribute", Namespace.NO_NAMESPACE))));
        assertTrue(detector.hasAttributeConflict(root,
            xsd.resolveAttributeDeclaration(root, new XmlName("sameAttribute", sn1))));
    }

    @Test
    public void retainsBuiltInAttributePrefix() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("prefixConflictDetectorTest.xsd");
        Document xml = new Document(new Element("root", Namespace.getNamespace(NS))
            .setAttribute("lang", "de", Namespace.XML_NAMESPACE));
        assertEquals("de", new Xml2JsonSerializer(xsd, new SerializerSettings())
            .serialize(xml).path("@xml:lang").asText());
    }

}
