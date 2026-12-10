package org.mycore.xsonify.xml;

import java.io.IOException;
import java.net.URL;

import org.jdom2.Document;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;

public abstract class XmlBaseTest {

    public static final Namespace XSI_NS = Namespace.getNamespace("xsi", "http://www.w3.org/2001/XMLSchema-instance");
    public static final Namespace XLINK_NS = Namespace.getNamespace("xlink", "http://www.w3.org/1999/xlink");
    public static final Namespace MODS_NS = Namespace.getNamespace("mods", "http://www.loc.gov/mods/v3");
    public static final Namespace CMD_NS = Namespace.getNamespace("cmd", "http://www.cdlib.org/inside/diglib/copyrightMD");

    public static Document getXml(String resourceName) throws JDOMException, IOException {
        URL resource = XmlBaseTest.class.getResource(resourceName);
        if (resource == null) {
            throw new IllegalArgumentException("Unable to locate resource '" + resourceName + "'.");
        }
        return new SAXBuilder().build(resource);
    }

}
