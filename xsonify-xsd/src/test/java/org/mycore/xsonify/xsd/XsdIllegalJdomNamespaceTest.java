package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * Tests that a schema declaring namespace URIs JDOM rejects (but Xerces accepts) still loads.
 */
public class XsdIllegalJdomNamespaceTest {

    @Test
    public void load() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("illegalJdomNamespaceTest.xsd");
        assertNotNull(xsd.getGlobalElementDeclaration(new XmlExpandedName("root", "")));
        // the namespaces JDOM rejects are left out, the others are kept
        assertNull(xsd.collectNamespaces("v"));
        assertNull(xsd.collectNamespaces("d"));
        assertNull(xsd.collectNamespaces("m"));
        assertEquals("http://example.org/ok", xsd.collectNamespaces("ok").iterator().next().getURI());
    }

}
