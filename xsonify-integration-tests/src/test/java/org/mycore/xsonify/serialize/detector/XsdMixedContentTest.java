package org.mycore.xsonify.serialize.detector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.jdom2.Namespace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

public class XsdMixedContentTest extends XsdDetectorTest {

    @Test
    public void getMixedContentElements() throws Exception {
        Xsd modsXsd = XsdUtil.getXsdFromCatalog("mods-3-8.xsd");

        List<XmlExpandedName> mixed = modsXsd.getElementDeclarations().stream()
            .filter(XsdElementDeclaration::isMixed)
            .map(XsdElementDeclaration::getName)
            .toList();
        assertEquals(6, mixed.size());
        assertTrue(mixed.contains(new XmlExpandedName("extension", "http://www.loc.gov/mods/v3")));
        assertTrue(mixed.contains(new XmlExpandedName("cartographicExtension", "http://www.loc.gov/mods/v3")));
        assertTrue(mixed.contains(new XmlExpandedName("holdingExternal", "http://www.loc.gov/mods/v3")));
        assertTrue(mixed.contains(new XmlExpandedName("accessCondition", "http://www.loc.gov/mods/v3")));
        assertTrue(mixed.contains(new XmlExpandedName("title", "http://www.w3.org/1999/xlink")));
        assertTrue(mixed.contains(new XmlExpandedName("resource", "http://www.w3.org/1999/xlink")));
    }

    @Test
    public void is() throws Exception {
        Xsd testXsd = XsdUtil.getXsdFromCatalog("test.xsd");
        Map<String, Namespace> ns = getNamespaces(testXsd);

        Assertions.assertFalse(testXsd.resolveDeclarationPath(XmlPath.of("/root", ns)).getLast().isMixed());
        XsdElementDeclaration child = testXsd.resolveDeclarationPath(XmlPath.of("/root/et:mixedContentTest", ns)).getLast();
        Assertions.assertTrue(child.isMixed());
    }

}
