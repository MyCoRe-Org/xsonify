package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class XmlPathTest extends XmlBaseTest {

    @Test
    public void ofPath() throws XmlException {
        Map<String, Namespace> namespaceMap = new HashMap<>();
        namespaceMap.put("", MODS_NS);
        namespaceMap.put(XLINK_NS.getPrefix(), XLINK_NS);
        Assertions.assertEquals(
            "/mods",
            XmlPath.of("/mods", namespaceMap).toString());
        assertEquals(
            "/mods/@name",
            XmlPath.of("/mods/@name", namespaceMap).toString());
        assertEquals(
            "/mods/titleInfo",
            XmlPath.of("/mods/titleInfo", namespaceMap).toString());
        assertEquals(
            "/mods/titleInfo/@xlink:href",
            XmlPath.of("/mods/titleInfo/@xlink:href", namespaceMap).toString());
    }

    @Test
    public void ofElement() throws Exception {
        Document xml = getXml("/xml/mods-simple.xml");
        assertEquals(
            "/mods:mods",
            XmlPath.of(xml.getRootElement()).toString());
        assertEquals(
            "/mods:mods/mods:titleInfo",
            XmlPath.of(xml.getRootElement().getChild("titleInfo", MODS_NS)).toString());
        assertEquals(
            "/mods:mods/mods:titleInfo/@xlink:type",
            XmlPath.of(xml.getRootElement().getChild("titleInfo", MODS_NS).getAttribute("type", XLINK_NS)).toString());
    }

}
