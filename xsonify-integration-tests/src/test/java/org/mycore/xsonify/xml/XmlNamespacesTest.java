package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.junit.jupiter.api.Test;

public class XmlNamespacesTest extends XmlBaseTest {

    @Test
    public void resolveDefaultNamespaceWithUnqualifiedAttribute() throws Exception {
        Document document = new SAXBuilder().build(new StringReader("""
            <root xmlns="urn:root" xmlns:p="urn:box">
              <p:box id="123"/>
              <p:box xmlns="" id="456"/>
            </root>"""));
        List<Element> boxes = document.getRootElement().getChildren();

        assertEquals("urn:root", XmlNamespaces.resolve(boxes.getFirst(), "").getURI());
        assertEquals("", XmlNamespaces.resolve(boxes.getLast(), "").getURI());
    }

    @Test
    public void collect() throws Exception {
        Document xmlDocument = getXml("/xml/mods-simple.xml");
        Map<String, LinkedHashSet<Namespace>> namespaces = XmlNamespaces.collect(xmlDocument.getRootElement());
        assertEquals(List.of("mods", "xlink"), List.copyOf(namespaces.keySet()));
        assertEquals(Set.of(MODS_NS), namespaces.get("mods"));
        assertEquals(Set.of(XLINK_NS), namespaces.get("xlink"));
    }

}
