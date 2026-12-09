package org.mycore.xsonify.serialize;

import static org.mycore.xsonify.xml.XmlBaseTest.CMD_NS;
import static org.mycore.xsonify.xml.XmlBaseTest.MODS_NS;
import static org.mycore.xsonify.xml.XmlBaseTest.XLINK_NS;
import static org.mycore.xsonify.xml.XmlBaseTest.XSI_NS;

import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.AdditionalNamespaceDeclarationStrategy;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettings.XsAnyNamespaceStrategy;
import org.mycore.xsonify.xml.XmlDocument;
import org.mycore.xsonify.xml.XmlElement;
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespace;
import org.mycore.xsonify.xml.XmlParser;
import org.mycore.xsonify.xml.XmlSaxParser;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;


import com.fasterxml.jackson.databind.node.ObjectNode;

public class SerializerIntegrationTest {

    public static final XmlNamespace TEST_NS = new XmlNamespace("", "https://test.com/v1");

    public static final XmlNamespace ELEMENT_NS = new XmlNamespace("et", "https://test.com/element");

    public static final XmlNamespace CIRCULAR_NS = new XmlNamespace("ct", "https://test.com/circular");

    public static final XmlNamespace REDEFINE_NS = new XmlNamespace("re", "https://test.com/redefine");

    public static final XmlNamespace ORDER_NS = new XmlNamespace("ot", "https://test.com/order");

    public static final XmlNamespace ATTRIBUTE_NS = new XmlNamespace("at", "https://test.com/attribute");

    @Disabled
    @Test
    public void test() throws Exception {
        // load xml
        URL resource = getResource("/xml/bibthk_mods_00005057.xml");
        XmlParser parser = new XmlSaxParser();
        XmlDocument xmlDocument = parser.parse(resource);

        // System.out.println(xmlDocument.toXml(true));

        // load xsd
        String schemaLocation = XsdUtil.getXsdSchemaLocation(xmlDocument);
        Xsd xsd = XsdUtil.getXsdFromCatalog(schemaLocation);

        // to json
        SerializerSettings settings = new SerializerSettingsBuilder()
            .omitRootElement(false)
            .elementPrefixHandling(SerializerSettings.PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(SerializerSettings.PrefixHandling.RETAIN_ORIGINAL)
            .additionalNamespaceDeclarationStrategy(SerializerSettings.AdditionalNamespaceDeclarationStrategy.NONE)
            //.namespaceHandling(SerializerSettings.NamespaceDeclaration.ADD)
            //.plainTextHandling(SerializerSettings.PlainTextHandling.SIMPLIFY_OR_WRAP)
            //.jsonStructure(SerializerSettings.JsonStructure.SCHEMA_BASED)

            //.mixedContentHandling(SerializerSettings.MixedContentHandling.UTF_8_ENCODING)
            .build();
        Xml2JsonSerializer xml2jsonSerializer = new Xml2JsonSerializer(xsd, settings);

        ObjectNode serializedJson = xml2jsonSerializer.serialize(xmlDocument);
        System.out.println(serializedJson.toPrettyString());

        //Map<String, XmlNamespace> stringXmlNamespaceMap = xmlDocument.collectNamespaces();

        // back to xml
        Json2XmlSerializer json2xmlSerializer = new Json2XmlSerializer(xsd, settings)
            .addNamespace(new XmlNamespace("xsi", "http://www.w3.org/2001/XMLSchema-instance"))
            .addNamespace(new XmlNamespace("mods", "http://www.loc.gov/mods/v3"));

        XmlDocument serializedXml = json2xmlSerializer.serialize(serializedJson);
        System.out.println(serializedXml.toXml(true));
    }

    @Test
    public void modsSimple() throws Exception {
        // xs:any content of mods:accessCondition is in the empty namespace
        test(getResource("/xml/mods-simple.xml"), new XmlName("mods", MODS_NS), List.of(XLINK_NS),
            true, XsAnyNamespaceStrategy.USE_EMPTY);
    }

    /**
     * json2xml with only the local name of the root, like MyCoRe configures it: the namespace comes from the schema.
     */
    @Test
    public void rootLocalName() throws Exception {
        XmlDocument xml = new XmlSaxParser().parse(getResource("/xml/mods-simple.xml"));
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = new SerializerSettings();
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings);
        json2xml.setNamespaces(List.of(XLINK_NS));

        json2xml.setRootLocalName("mods");
        XmlDocument result = json2xml.serialize(json);

        // without a prefix for it, the namespace of the root is the default namespace
        Assertions.assertEquals(new XmlNamespace("", MODS_NS.uri()), result.getRoot().getNamespace());
        XmlEqualityChecker.EqualityResult equality = new XmlEqualityChecker()
            .setIgnoreAdditionalNamespaces(true)
            .setIgnoreElementPrefix(true)
            .equalsWithResult(xml.getRoot(), result.getRoot());
        Assertions.assertTrue(equality.isEqual(), equality::getDifference);

        json2xml.setNamespaces(List.of(MODS_NS, XLINK_NS));
        Assertions.assertEquals(MODS_NS, json2xml.serialize(json).getRoot().getNamespace());

        json2xml.setRootLocalName("unknown");
        Assertions.assertThrows(SerializationException.class, () -> json2xml.serialize(json));
    }

    @Test
    public void jpjournal() throws Exception {
        test(getResource("/xml/jportal_jpjournal_00000109.xml"), new XmlName("mycoreobject", XmlNamespace.EMPTY),
            List.of(XSI_NS, XLINK_NS), true, XsAnyNamespaceStrategy.USE_EMPTY);
    }

    @Test
    public void openagrar() throws Exception {
        // xs:any content of mods:accessCondition is in a foreign namespace (cmd), which OMIT can't restore
        test(getResource("/xml/openagrar_mods_00084602.xml"), new XmlName("mycoreobject", XmlNamespace.EMPTY),
            List.of(XSI_NS, XLINK_NS, MODS_NS, CMD_NS), true, null);
    }

    @Test
    public void bibthk() throws Exception {
        test(getResource("/xml/bibthk_mods_00005057.xml"), new XmlName("mycoreobject", XmlNamespace.EMPTY),
            List.of(XSI_NS, XLINK_NS, MODS_NS), true, XsAnyNamespaceStrategy.USE_EMPTY);
    }

    @Test
    public void testXml() throws Exception {
        // xs:any content of anyTest inherits the namespace of its parent
        test(getResource("/xml/test.xml"), new XmlName("root", TEST_NS),
            List.of(XSI_NS, XLINK_NS, ELEMENT_NS, REDEFINE_NS, CIRCULAR_NS, ORDER_NS, ATTRIBUTE_NS),
            true, XsAnyNamespaceStrategy.USE_PARENT);
    }

    private URL getResource(String name) {
        return SerializerIntegrationTest.class.getResource(name);
    }

    /**
     * Serializes the document to json and back to xml with many combinations of settings and compares the result
     * with the original.
     *
     * @param resource            the xml document
     * @param rootName            the root name, required by json2xml if the root element is omitted
     * @param namespaces          the namespaces json2xml should use for prefixes
     * @param orderRetained       whether the element order is expected to be retained
     * @param omitXsAnyNamespaces the strategy which restores the namespaces of xs:any content when namespace
     *                            declarations are omitted, or {@code null} if no strategy can (foreign namespaces)
     */
    private void test(URL resource, XmlName rootName, List<XmlNamespace> namespaces, boolean orderRetained,
        XsAnyNamespaceStrategy omitXsAnyNamespaces) throws Exception {
        XmlParser parser = new XmlSaxParser();
        XmlDocument xmlDocument = parser.parse(resource);

        String schemaLocation = XsdUtil.getXsdSchemaLocation(xmlDocument);
        Xsd xsd = XsdUtil.getXsdFromCatalog(schemaLocation);

        SerializerSettings defaults = new SerializerSettings();
        Function<UnaryOperator<SerializerSettingsBuilder>, SerializerSettings> settings
            = change -> change.apply(new SerializerSettingsBuilder().resetTo(defaults)).build();

        // full include: root element, original prefixes and namespaces -> no root name and namespaces required
        test(xmlDocument, xsd, null, new ArrayList<>(), orderRetained, settings.apply(b -> b
            .omitRootElement(false)
            .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .namespaceHandling(NamespaceDeclaration.ADD)));

        Map<String, SerializerSettings> cases = new LinkedHashMap<>();
        cases.put("default", defaults);
        cases.put("include root element", settings.apply(b -> b.omitRootElement(false)));
        // json structure
        cases.put("single or array", settings.apply(b -> b.jsonStructure(JsonStructure.SINGLE_OR_ARRAY)));
        cases.put("enforce array", settings.apply(b -> b.jsonStructure(JsonStructure.ENFORCE_ARRAY)));
        cases.put("enforce array, always wrap", settings.apply(b -> b.jsonStructure(JsonStructure.ENFORCE_ARRAY)
            .plainTextHandling(PlainTextHandling.ALWAYS_WRAP)));
        // plain text
        cases.put("always wrap", settings.apply(b -> b.plainTextHandling(PlainTextHandling.ALWAYS_WRAP)));
        cases.put("simplify if possible",
            settings.apply(b -> b.plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)));
        // prefixes
        cases.put("retain attribute prefixes",
            settings.apply(b -> b.attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)));
        cases.put("retain element prefixes",
            settings.apply(b -> b.elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)));
        // text and mixed content
        cases.put("no text normalization", settings.apply(b -> b.normalizeText(false)));
        cases.put("utf-8 mixed content",
            settings.apply(b -> b.mixedContentHandling(MixedContentHandling.UTF_8_ENCODING)));
        // namespaces
        cases.put("add namespaces", settings.apply(b -> b.namespaceHandling(NamespaceDeclaration.ADD)));
        cases.put("move namespaces to root", settings.apply(
            b -> b.additionalNamespaceDeclarationStrategy(AdditionalNamespaceDeclarationStrategy.MOVE_TO_ROOT)));
        cases.put("keep namespace declarations", settings.apply(
            b -> b.additionalNamespaceDeclarationStrategy(AdditionalNamespaceDeclarationStrategy.NONE)));
        if (omitXsAnyNamespaces != null) {
            cases.put("omit namespaces, xs:any " + omitXsAnyNamespaces, settings.apply(b -> b
                .namespaceHandling(NamespaceDeclaration.OMIT)
                .xsAnyNamespaceStrategy(omitXsAnyNamespaces)));
        }
        for (Map.Entry<String, SerializerSettings> testCase : cases.entrySet()) {
            System.out.println("round trip: " + testCase.getKey());
            test(xmlDocument, xsd, rootName, namespaces, orderRetained, testCase.getValue());
        }

        // fixed attributes
        for (FixedAttributeHandling handling : List.of(FixedAttributeHandling.OMIT_IN_JSON,
            FixedAttributeHandling.OMIT_FULLY)) {
            testFixedAttributes(xmlDocument, xsd, rootName, namespaces,
                settings.apply(b -> b.fixedAttributeHandling(handling)));
        }
    }

    private void test(XmlDocument xmlDocument, Xsd xsd, XmlName rootName, List<XmlNamespace> namespaces,
        boolean orderRetained, SerializerSettings settings) {
        ObjectNode serializedJson = null;
        XmlDocument serializedDocument = null;
        try {
            serializedJson = new Xml2JsonSerializer(xsd, settings).serialize(xmlDocument);
            serializedDocument = toXml(xsd, rootName, namespaces, settings, serializedJson);

            XmlEqualityChecker equalityChecker = new XmlEqualityChecker()
                .setIgnoreOrder(!orderRetained)
                .setNormalizeText(settings.normalizeText())
                .setIgnoreAdditionalNamespaces(true)
                .setIgnoreElementPrefix(settings.elementPrefixHandling().equals(PrefixHandling.OMIT_IF_NO_CONFLICT));
            XmlEqualityChecker.EqualityResult equalityResult
                = equalityChecker.equalsWithResult(xmlDocument.getRoot(), serializedDocument.getRoot());
            if (!equalityResult.isEqual()) {
                System.out.println(settings);
                System.out.println(equalityResult.getDifference());
                print(xmlDocument, serializedJson, serializedDocument);
                Assertions.fail("round trip differs for " + settings);
            }
        } catch (Exception exception) {
            print(xmlDocument, serializedJson, serializedDocument);
            Assertions.fail("exception while testing " + settings, exception);
        }
    }

    /**
     * Fixed attributes are omitted in json. With {@link FixedAttributeHandling#OMIT_IN_JSON} json2xml adds all fixed
     * attributes of the schema, also optional ones that were not in the original. With
     * {@link FixedAttributeHandling#OMIT_FULLY} they are dropped. In both cases the xml differs from the original
     * only by fixed attributes, so its json has to be equal to the json of the original.
     */
    private void testFixedAttributes(XmlDocument xmlDocument, Xsd xsd, XmlName rootName,
        List<XmlNamespace> namespaces, SerializerSettings settings) throws Exception {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xmlDocument);
        XmlDocument serializedDocument = toXml(xsd, rootName, namespaces, settings, json);
        assertAttributesHaveValues(serializedDocument.getRoot());
        ObjectNode roundTripJson = new Xml2JsonSerializer(xsd, settings).serialize(serializedDocument);
        Assertions.assertEquals(json, roundTripJson, settings.fixedAttributeHandling().toString());
    }

    private static void assertAttributesHaveValues(XmlElement element) {
        element.getAttributes().forEach(attribute -> Assertions.assertNotNull(attribute.getValue(),
            () -> "attribute without value: " + attribute.getQualifiedName() + " in " + element.getName()));
        element.getElements().forEach(SerializerIntegrationTest::assertAttributesHaveValues);
    }

    private static XmlDocument toXml(Xsd xsd, XmlName rootName, List<XmlNamespace> namespaces,
        SerializerSettings settings, ObjectNode json) throws SerializationException {
        Json2XmlSerializer jsonSerializer = new Json2XmlSerializer(xsd, settings);
        jsonSerializer.setRootName(rootName);
        jsonSerializer.setNamespaces(namespaces);
        return jsonSerializer.serialize(json);
    }

    private static void print(XmlDocument xmlDocument, ObjectNode serializedJson, XmlDocument serializedDocument) {
        System.out.println("\n===== Original XML =====");
        System.out.println(xmlDocument.toXml(true));
        System.out.println("\n===== Serialized JSON =====");
        System.out.println(serializedJson != null ? serializedJson.toPrettyString() : "json is null");
        System.out.println("\n===== Serialized XML from JSON =====");
        System.out.println(serializedDocument != null ? serializedDocument.toXml(true) : "xml is null");
    }

}
