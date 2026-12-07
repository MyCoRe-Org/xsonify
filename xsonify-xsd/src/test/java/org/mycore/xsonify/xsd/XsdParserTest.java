package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;

public class XsdParserTest {

    /**
     * A schema document with a DOCTYPE: its relative DTD is resolved against the schema document, and it is not a
     * schema document itself.
     */
    @Test
    public void doctype() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("doctypeTest.xsd");
        assertNotNull(xsd.getGlobalElementDeclaration(new XmlExpandedName("doctypeTest", "https://test.com/doctype")));
        assertEquals(List.of("doctypeTest.xsd"), List.copyOf(xsd.getDocumentMap().keySet()));
    }

}
