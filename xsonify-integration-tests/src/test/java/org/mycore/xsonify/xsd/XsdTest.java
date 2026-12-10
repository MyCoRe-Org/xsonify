package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mycore.xsonify.xml.XmlBaseTest.MODS_NS;

import org.jdom2.Namespace;
import org.junit.jupiter.api.Test;

public class XsdTest extends XsdBaseTest {

    @Test
    public void getTargetNamespace() throws Exception {
        Xsd modsXsd = getXsd("mods-3-8.xsd");
        assertEquals(MODS_NS.getURI(), modsXsd.getTargetNamespace());

        Xsd testXsd = getXsd("test.xsd");
        assertEquals("https://test.com/v1", testXsd.getTargetNamespace());

        Xsd journalXsd = getXsd("datamodel-jpjournal.xsd");
        assertEquals(Namespace.NO_NAMESPACE.getURI(), journalXsd.getTargetNamespace());
    }

}
