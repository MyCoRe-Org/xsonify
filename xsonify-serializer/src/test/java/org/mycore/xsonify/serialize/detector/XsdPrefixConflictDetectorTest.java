package org.mycore.xsonify.serialize.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlNamespace;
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
        Map<String, XmlNamespace> namespaces = Map.of(
            "", new XmlNamespace("", NS),
            "sn1", new XmlNamespace("sn1", "https://test.com/sameName1"),
            "sn2", new XmlNamespace("sn2", "https://test.com/sameName2"));

        assertFalse(detector.detect("/root", namespaces));
        assertFalse(detector.detect("/root/noConflictElement", namespaces));
        assertTrue(detector.detect("/root/sn1:sameName", namespaces));
        assertTrue(detector.detect("/root/sn2:sameName", namespaces));
        assertFalse(detector.detect("/root/@noConflictAttribute", namespaces));
        assertTrue(detector.detect("/root/@sn1:sameAttribute", namespaces));
        // built-in attributes are not declared, their prefix is kept
        assertTrue(detector.detect("/root/@xml:lang", namespaces));
    }

}
