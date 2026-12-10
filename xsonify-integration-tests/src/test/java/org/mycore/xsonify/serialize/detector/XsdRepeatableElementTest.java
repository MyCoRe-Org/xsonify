package org.mycore.xsonify.serialize.detector;

import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

public class XsdRepeatableElementTest extends XsdDetectorTest {

    @Test
    public void is() throws Exception {
        Xsd testXsd = XsdUtil.getXsdFromCatalog("test.xsd");


        Map<String, Namespace> ns = getNamespaces(testXsd);

        // basic tests
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/someNotExistingElement", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/et:parent/someNotExistingElement", ns)));

        // test refCircleTest
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/ct:refCircleTest", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:refCircleTest/ct:refCircleTest", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:refCircleTest/ct:refCircleTest/ct:refCircleTest", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:refCircleTest/ct:refCircleTest/ct:circleEnd", ns)));

        // test complexTypeCircleTest
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/ct:complexTypeCircleTest", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:complexTypeCircleTest/ct:circle", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:complexTypeCircleTest/ct:circle/ct:circle", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:complexTypeCircleTest/ct:circle/ct:circleEnd", ns)));

        // test groupCircleTest
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/ct:groupCircleTest", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/ct:groupCircleTest/ct:circle", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:groupCircleTest/ct:circle/ct:circle", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ct:groupCircleTest/ct:circle/ct:circle/ct:circleEnd", ns)));

        // test deepTest
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/et:deepTest", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/et:deepTest/et:l_1_1", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/et:deepTest/et:l_2_1", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/et:deepTest/et:l_1_1/et:l_1_2", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/et:deepTest/et:l_2_1/et:l_2_2", ns)));

        // test parent/child
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/et:parent", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/et:parent/et:child", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/et:parent/et:child/et:name", ns)));

        // restriction
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/rt:elementRestrictionTest", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/rt:elementRestrictionTest/se:element", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/rt:elementRestrictionTest/se:element/se:element", ns)));

        // extension
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/xt:elementExtensionTest", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/xt:elementExtensionTest/se:element", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/xt:elementExtensionTest/xt:subElement", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/xt:elementExtensionTest/xt:subExtension/xt:element3", ns)));

        // include & redefine
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/re:includeA", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/re:includeA/re:A", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/re:includeB/re:includeA", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/re:includeB/re:B", ns)));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/re:includeB/re:C", ns)));

        // order
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of("/root/ot:orderTest/ot:o1", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ot:orderTest/ot:o2", ns)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of("/root/ot:orderTest/ot:o3", ns)));

        // test xml mapping
        Document testXml = getXmlDocument("/xml/test.xml");
        Element root = testXml.getRootElement();

        Element refCircleTestRoot = root.getChild("refCircleTest", root.getNamespace("ct"));
        Assertions.assertTrue(isRepeatable(testXsd, XmlPath.of(refCircleTestRoot)));
        Assertions.assertFalse(isRepeatable(testXsd, XmlPath.of(refCircleTestRoot.getChildren().getFirst())));
    }

    /**
     * A local element declared more than once with the same name in one content model is repeatable, even if
     * each declaration has maxOccurs="1" (issue #2).
     */
    @Test
    public void repeatedDeclaration() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("xsd/test/repeatableElementTest.xsd");

        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/untyped")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/builtIn")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/simpleType")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/complexType")));
        Assertions.assertFalse(isRepeatable(xsd, XmlPath.of("/root/complexType/x")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/inGroup")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/root/unboundedSimpleType")));
        Assertions.assertFalse(isRepeatable(xsd, XmlPath.of("/root/separator1")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/extension/inBase")));
    }

    /**
     * Elements and groups have separate names. An element and a group with the same name in one content model
     * neither repeat nor replace each other.
     */
    @Test
    public void elementAndGroupWithSameName() throws Exception {
        Xsd xsd = XsdUtil.getXsdFromResource("xsd/test/repeatableElementTest.xsd");

        Assertions.assertFalse(isRepeatable(xsd, XmlPath.of("/nameConflict/item")));
        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/nameConflict/g")));
        Assertions.assertFalse(isRepeatable(xsd, XmlPath.of("/nameConflict/h")));

        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/elementBeforeGroup/item")));

        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/groupBeforeElement/g")));
        Assertions.assertFalse(isRepeatable(xsd, XmlPath.of("/groupBeforeElement/item")));

        Assertions.assertTrue(isRepeatable(xsd, XmlPath.of("/groupBetweenElements/item")));
    }

    private static boolean isRepeatable(Xsd xsd, XmlPath childPath) throws Exception {
        XmlPath parentPath = new XmlPath(childPath.nodes().subList(0, childPath.size() - 1));
        XsdElementDeclaration parent = xsd.resolveDeclarationPath(parentPath).getLast();
        return parent.isRepeatable(childPath.last().name().expandedName());
    }

}
