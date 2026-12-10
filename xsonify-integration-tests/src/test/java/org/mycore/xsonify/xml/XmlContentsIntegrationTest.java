package org.mycore.xsonify.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.jdom2.Content;
import org.jdom2.Element;
import org.junit.jupiter.api.Test;

public class XmlContentsIntegrationTest extends XmlBaseTest {

    private static final String ACCESS_STRING = "<access type=\"public\">Open <b>S</b>ource</access>";

    @Test
    public void encodeContent() throws Exception {
        Element accessCondition = getXml("/xml/mods-simple.xml").getRootElement()
            .getChild("accessCondition", MODS_NS);
        assertEquals(ACCESS_STRING, XmlContents.encodeContent(accessCondition, true));
        // the text as it is, the whitespace-only text between the elements is formatting
        assertEquals("<access type=\"public\">\n      Open <b>S\n    </b>ource\n    </access>",
            XmlContents.encodeContent(accessCondition, false));
    }

    @Test
    public void decodeContent() throws Exception {
        List<Content> contentList = XmlContents.decodeContent(ACCESS_STRING, List.of());
        Element tempElement = new Element("temp");
        tempElement.addContent(contentList);
        assertEquals(ACCESS_STRING, XmlContents.encodeContent(tempElement, true));
    }

}
