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

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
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
import org.mycore.xsonify.xml.XmlEqualityChecker;
import org.mycore.xsonify.xml.XmlName;
import org.mycore.xsonify.xml.XmlNamespaces;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdUtil;

import com.fasterxml.jackson.databind.node.ObjectNode;

public class SerializerIntegrationTest {

    public static final Namespace TEST_NS = Namespace.getNamespace("", "https://test.com/v1");

    public static final Namespace ELEMENT_NS = Namespace.getNamespace("et", "https://test.com/element");

    public static final Namespace CIRCULAR_NS = Namespace.getNamespace("ct", "https://test.com/circular");

    public static final Namespace REDEFINE_NS = Namespace.getNamespace("re", "https://test.com/redefine");

    public static final Namespace ORDER_NS = Namespace.getNamespace("ot", "https://test.com/order");

    public static final Namespace ATTRIBUTE_NS = Namespace.getNamespace("at", "https://test.com/attribute");

    @Disabled
    @Test
    public void test() throws Exception {
        // load xml
        URL resource = getResource("/xml/bibthk_mods_00005057.xml");
        Document xmlDocument = new SAXBuilder().build(resource);

        // System.out.println(new XMLOutputter(Format.getPrettyFormat()).outputString(xmlDocument));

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

        //Map<String, Namespace> stringXmlNamespaceMap = xmlDocument.collectNamespaces();

        // back to xml
        Json2XmlSerializer json2xmlSerializer = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.inferRoot(List.of(XSI_NS, MODS_NS)));

        Document serializedXml = json2xmlSerializer.serialize(serializedJson);
        System.out.println(new XMLOutputter(Format.getPrettyFormat()).outputString(serializedXml));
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
        Document xml = new SAXBuilder().build(getResource("/xml/mods-simple.xml"));
        Xsd xsd = XsdUtil.getXsdFromCatalog(XsdUtil.getXsdSchemaLocation(xml));
        SerializerSettings settings = new SerializerSettings();
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xml);
        List<Namespace> namespaces = new ArrayList<>(List.of(XLINK_NS));
        Json2XmlSerializer json2xml = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootLocalName("mods", namespaces));
        namespaces.add(MODS_NS);
        Document result = json2xml.serialize(json);

        // without a prefix for it, the namespace of the root is the default namespace
        Assertions.assertEquals("", result.getRootElement().getNamespacePrefix());
        Assertions.assertEquals(MODS_NS.getURI(), result.getRootElement().getNamespaceURI());
        XmlEqualityChecker.EqualityResult equality = new XmlEqualityChecker()
            .setIgnoreAdditionalNamespaces(true)
            .setIgnoreElementPrefix(true)
            .equalsWithResult(xml.getRootElement(), result.getRootElement());
        Assertions.assertTrue(equality.isEqual(), equality::getDifference);

        Json2XmlSerializer prefixed = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootLocalName("mods", namespaces));
        Assertions.assertTrue(XmlNamespaces.same(MODS_NS, prefixed.serialize(json).getRootElement().getNamespace()));

        Json2XmlSerializer unknown = new Json2XmlSerializer(xsd, settings,
            Json2XmlSerializer.Options.withRootLocalName("unknown", namespaces));
        Assertions.assertThrows(SerializationException.class, () -> unknown.serialize(json));
    }

    @Test
    public void jpjournal() throws Exception {
        test(getResource("/xml/jportal_jpjournal_00000109.xml"), new XmlName("mycoreobject", Namespace.NO_NAMESPACE),
            List.of(XSI_NS, XLINK_NS), true, XsAnyNamespaceStrategy.USE_EMPTY);
    }

    @Test
    public void openagrar() throws Exception {
        // xs:any content of mods:accessCondition is in a foreign namespace (cmd), which OMIT can't restore
        test(getResource("/xml/openagrar_mods_00084602.xml"), new XmlName("mycoreobject", Namespace.NO_NAMESPACE),
            List.of(XSI_NS, XLINK_NS, MODS_NS, CMD_NS), true, null);
    }

    @Test
    public void bibthk() throws Exception {
        test(getResource("/xml/bibthk_mods_00005057.xml"), new XmlName("mycoreobject", Namespace.NO_NAMESPACE),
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
    private void test(URL resource, XmlName rootName, List<Namespace> namespaces, boolean orderRetained,
        XsAnyNamespaceStrategy omitXsAnyNamespaces) throws Exception {
        Document xmlDocument = new SAXBuilder().build(resource);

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

    private void test(Document xmlDocument, Xsd xsd, XmlName rootName, List<Namespace> namespaces,
        boolean orderRetained, SerializerSettings settings) {
        ObjectNode serializedJson = null;
        Document serializedDocument = null;
        try {
            serializedJson = new Xml2JsonSerializer(xsd, settings).serialize(xmlDocument);
            serializedDocument = toXml(xsd, rootName, namespaces, settings, serializedJson);

            XmlEqualityChecker equalityChecker = new XmlEqualityChecker()
                .setIgnoreOrder(!orderRetained)
                .setNormalizeText(settings.normalizeText())
                .setIgnoreAdditionalNamespaces(true)
                .setIgnoreElementPrefix(settings.elementPrefixHandling().equals(PrefixHandling.OMIT_IF_NO_CONFLICT));
            XmlEqualityChecker.EqualityResult equalityResult
                = equalityChecker.equalsWithResult(xmlDocument.getRootElement(), serializedDocument.getRootElement());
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
    private void testFixedAttributes(Document xmlDocument, Xsd xsd, XmlName rootName,
        List<Namespace> namespaces, SerializerSettings settings) throws Exception {
        ObjectNode json = new Xml2JsonSerializer(xsd, settings).serialize(xmlDocument);
        Document serializedDocument = toXml(xsd, rootName, namespaces, settings, json);
        assertAttributesHaveValues(serializedDocument.getRootElement());
        ObjectNode roundTripJson = new Xml2JsonSerializer(xsd, settings).serialize(serializedDocument);
        Assertions.assertEquals(json, roundTripJson, settings.fixedAttributeHandling().toString());
    }

    private static void assertAttributesHaveValues(Element element) {
        element.getAttributes().forEach(attribute -> Assertions.assertNotNull(attribute.getValue(),
            () -> "attribute without value: " + attribute.getQualifiedName() + " in " + element.getName()));
        element.getChildren().forEach(SerializerIntegrationTest::assertAttributesHaveValues);
    }

    private static Document toXml(Xsd xsd, XmlName rootName, List<Namespace> namespaces,
        SerializerSettings settings, ObjectNode json) throws SerializationException {
        Json2XmlSerializer.Options options = rootName == null
            ? Json2XmlSerializer.Options.inferRoot(namespaces)
            : Json2XmlSerializer.Options.withRootName(rootName, namespaces);
        Json2XmlSerializer jsonSerializer = new Json2XmlSerializer(xsd, settings, options);
        return jsonSerializer.serialize(json);
    }

    private static void print(Document xmlDocument, ObjectNode serializedJson, Document serializedDocument) {
        System.out.println("\n===== Original XML =====");
        System.out.println(new XMLOutputter(Format.getPrettyFormat()).outputString(xmlDocument));
        System.out.println("\n===== Serialized JSON =====");
        System.out.println(serializedJson != null ? serializedJson.toPrettyString() : "json is null");
        System.out.println("\n===== Serialized XML from JSON =====");
        System.out.println(serializedDocument != null ? new XMLOutputter(Format.getPrettyFormat()).outputString(serializedDocument) : "xml is null");
    }

}
