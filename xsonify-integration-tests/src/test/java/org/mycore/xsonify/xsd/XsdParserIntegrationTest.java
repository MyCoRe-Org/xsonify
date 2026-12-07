package org.mycore.xsonify.xsd;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xsd.node.XsdAll;
import org.mycore.xsonify.xsd.node.XsdAny;
import org.mycore.xsonify.xsd.node.XsdAnyAttribute;
import org.mycore.xsonify.xsd.node.XsdAttribute;
import org.mycore.xsonify.xsd.node.XsdChoice;
import org.mycore.xsonify.xsd.node.XsdComplexContent;
import org.mycore.xsonify.xsd.node.XsdComplexType;
import org.mycore.xsonify.xsd.node.XsdElement;
import org.mycore.xsonify.xsd.node.XsdExtension;
import org.mycore.xsonify.xsd.node.XsdGroup;
import org.mycore.xsonify.xsd.node.XsdNode;
import org.mycore.xsonify.xsd.node.XsdRestriction;
import org.mycore.xsonify.xsd.node.XsdSequence;
import org.mycore.xsonify.xsd.node.XsdSimpleContent;
import org.mycore.xsonify.xsd.node.XsdSimpleType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class XsdParserIntegrationTest extends XsdBaseTest {

    @Test
    public void mods() throws Exception {
        Xsd xsd = getXsd("mods-3-8.xsd");
        Map<String, AtomicInteger> modsCounter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // the counts include the imported xlink schema (xlink-1999_mycore.xsd, the W3C XLink schema), written as
        // mods + xlink
        assertEquals(247 + 10, modsCounter.get(XsdElement.TYPE).get());
        assertEquals(61 + 6, modsCounter.get(XsdComplexType.TYPE).get());
        // - 20 in mods
        // - 6 due to extensions -> temporalDefinition & dateOtherDefinition
        // - 3 from xml namespace
        // - 10 from xlink namespace
        assertEquals(20 + 6 + 3 + 10, modsCounter.get(XsdSimpleType.TYPE).get());
        assertEquals(3 + 12, modsCounter.get(XsdGroup.TYPE).get());
        assertEquals(0, modsCounter.get(XsdAll.TYPE).get());
        assertEquals(16 + 1, modsCounter.get(XsdChoice.TYPE).get());
        // an additional xs:sequence is copied from xs:extension
        assertEquals(11 + 5, modsCounter.get(XsdSequence.TYPE).get());
        // an additional xs:any is copied from xs:extension
        assertEquals(2 + 3, modsCounter.get(XsdAny.TYPE).get());
        assertEquals(1, modsCounter.get(XsdComplexContent.TYPE).get());
        // 36 + 52 due to extensions
        assertEquals(36 + 52, modsCounter.get(XsdSimpleContent.TYPE).get());
    }

    @Test
    public void elementTest() throws Exception {
        Xsd xsd = getXsd("elementTest.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        // https://test.com/element
        assertEquals(22, counter.get(XsdElement.TYPE).get());
        assertEquals(8, counter.get(XsdComplexType.TYPE).get());
        assertEquals(8, counter.get(XsdChoice.TYPE).get());
        assertEquals(1, counter.get(XsdSequence.TYPE).get());
    }

    @Test
    public void testXsd() throws Exception {
        Xsd xsd = getXsd("test.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        //System.out.println(xsd.toTreeString());

        // https://test.com/v1
        // - includes includeTestA
        // - includes includeTestB
        // - includes sameNameTestA
        assertEquals(110, counter.get(XsdElement.TYPE).get());
        assertEquals(34, counter.get(XsdComplexType.TYPE).get());
        assertEquals(0, counter.get(XsdSimpleType.TYPE).get());
        assertEquals(6, counter.get(XsdGroup.TYPE).get());
        assertEquals(0, counter.get(XsdAll.TYPE).get());
        assertEquals(29, counter.get(XsdChoice.TYPE).get());
        assertEquals(6, counter.get(XsdSequence.TYPE).get());
        assertEquals(5, counter.get(XsdComplexContent.TYPE).get());
        assertEquals(0, counter.get(XsdSimpleContent.TYPE).get());
        assertEquals(2, counter.get(XsdRestriction.TYPE).get());
        assertEquals(3, counter.get(XsdExtension.TYPE).get());
    }

    @Test
    public void testCircular() throws Exception {
        Xsd xsd = getXsd("circularTest.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // https://test.com/circular
        // - includes includeTestA
        // - includes includeTestB
        // - includes sameNameTestB
        assertEquals(110, counter.get(XsdElement.TYPE).get());
        assertEquals(34, counter.get(XsdComplexType.TYPE).get());
        assertEquals(6, counter.get(XsdGroup.TYPE).get());
        assertEquals(29, counter.get(XsdChoice.TYPE).get());
    }

    @Test
    public void testRestriction() throws Exception {
        Xsd xsd = getXsd("restrictionTest.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // https://test.com/restriction
        // - restricts childType in elementTest.xsd
        assertEquals(4, counter.get(XsdElement.TYPE).get());
        assertEquals(2, counter.get(XsdComplexType.TYPE).get());
        assertEquals(1, counter.get(XsdRestriction.TYPE).get());
    }

    @Test
    public void testExtension() throws Exception {
        Xsd xsd = getXsd("extensionTest.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // https://test.com/extension
        // - extends childType in elementTest.xsd
        assertEquals(8, counter.get(XsdElement.TYPE).get());
        assertEquals(3, counter.get(XsdComplexType.TYPE).get());
        assertEquals(2, counter.get(XsdSequence.TYPE).get());
        assertEquals(3, counter.get(XsdChoice.TYPE).get());
        assertEquals(2, counter.get(XsdExtension.TYPE).get());
    }

    @Test
    public void includeCircleTest() throws Exception {
        Xsd xsd = getXsd("includeCircleTestA.xsd");
        Map<String, AtomicInteger> includeTestCounter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // includeTestA
        // - includes includeTestB
        assertEquals(6, includeTestCounter.get(XsdElement.TYPE).get());
        assertEquals(2, includeTestCounter.get(XsdComplexType.TYPE).get());
        assertEquals(2, includeTestCounter.get(XsdChoice.TYPE).get());
    }

    @Test
    public void testRedefine() throws Exception {
        Xsd xsd = getXsd("includeCircleRedefineTest.xsd");
        Map<String, AtomicInteger> redefineCounter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        // https://test.com/redefine
        // - extends childType in elementTest.xsd
        assertEquals(7, redefineCounter.get(XsdElement.TYPE).get());
        assertEquals(2, redefineCounter.get(XsdComplexContent.TYPE).get());
        assertEquals(1, redefineCounter.get(XsdExtension.TYPE).get());
        assertEquals(1, redefineCounter.get(XsdRestriction.TYPE).get());

        XsdNode includeAComplexType = xsd.getNamedNode(XsdComplexType.class,
            "{https://test.com/redefine}includeA");
        XsdElement elementNode = ((XsdElement) (includeAComplexType.getChildren().get(0).getChildren().get(0)
            .getChildren().get(0)
            .getChildren().get(1))).getReference();
        assertEquals("{https://test.com/redefine}includeB", elementNode.getDatatype().getName().toString());
    }

    @Test
    public void testRedefineABC() throws Exception {
        Xsd xsd = getXsd("redefineA.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        System.out.println(xsd.toTreeString());

        assertEquals(11, counter.get(XsdElement.TYPE).get());
        assertEquals(7, counter.get(XsdChoice.TYPE).get());
        assertEquals(4, counter.get(XsdExtension.TYPE).get());
    }

    @Test
    public void includeReferenceTest() throws Exception {
        Xsd xsd = getXsd("includeReferenceTestA.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        assertEquals(3, counter.get(XsdElement.TYPE).get());
        assertEquals(1, counter.get(XsdComplexType.TYPE).get());
        assertEquals(1, counter.get(XsdChoice.TYPE).get());

        System.out.println(xsd.toTreeString());
    }

    @Test
    public void attributeTest() throws Exception {
        Xsd xsd = getXsd("attributeTest.xsd");
        Map<String, AtomicInteger> counter = createCounter(xsd);

        assertEquals(3, counter.get(XsdAttribute.TYPE).get());
        assertEquals(1, counter.get(XsdAnyAttribute.TYPE).get());
    }

    /**
     * A schema document with a DOCTYPE, loaded through the catalog and as a resource: its relative DTD is resolved
     * against the schema document.
     */
    @Test
    public void doctypeTest() throws Exception {
        for (Xsd xsd : List.of(getXsd("doctypeTest.xsd"), XsdUtil.getXsdFromResource("xsd/test/doctypeTest.xsd"))) {
            Map<String, AtomicInteger> counter = createCounter(xsd);
            assertEquals(1, counter.get(XsdElement.TYPE).get());
        }
    }

    private Map<String, AtomicInteger> createCounter(Xsd xsd) {
        Map<String, AtomicInteger> counterMap = new LinkedHashMap<>();
        for (String nodeType : NODE_TYPES) {
            counterMap.put(nodeType, new AtomicInteger(0));
        }
        xsd.collectAll().forEach(node -> counterMap.get(node.getType()).incrementAndGet());
        return counterMap;
    }

}
