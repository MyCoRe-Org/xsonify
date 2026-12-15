package org.mycore.xsonify.serialize.internal.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettingsBuilder;
import org.mycore.xsonify.serialize.internal.model.JsonChild.Cardinality;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdBaseTest;
import org.mycore.xsonify.xsd.XsdElementDeclaration;

/**
 * Builds the JSON model of the test schemas with different settings and checks it against the declarations.
 */
public class JsonModelIntegrationTest extends XsdBaseTest {

    private static final String MODS = "http://www.loc.gov/mods/v3";

    private static final List<String> SCHEMAS = List.of("test.xsd", "elementTest.xsd", "circularTest.xsd",
        "restrictionTest.xsd", "extensionTest.xsd", "includeCircleTestA.xsd", "includeCircleRedefineTest.xsd",
        "includeReferenceTestA.xsd", "attributeTest.xsd", "orderTest.xsd", "qualifiedAttributeTest.xsd",
        "mods-3-8.xsd", "datamodel-mods.xsd", "datamodel-jpjournal.xsd", "MCRCondition.xsd");

    private static final List<SerializerSettings> SETTINGS = List.of(
        new SerializerSettings(),
        new SerializerSettingsBuilder()
            .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .jsonStructure(JsonStructure.ENFORCE_ARRAY)
            .plainTextHandling(PlainTextHandling.ALWAYS_WRAP)
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)
            .build(),
        new SerializerSettingsBuilder()
            .jsonStructure(JsonStructure.SINGLE_OR_ARRAY)
            .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_FULLY)
            .build());

    @Test
    public void build() throws Exception {
        for (String schema : SCHEMAS) {
            Xsd xsd = getXsd(schema);
            for (SerializerSettings settings : SETTINGS) {
                JsonModel model = new JsonModel(xsd, settings);
                assertFalse(model.getRoots().isEmpty(), schema);
                // an anonymous type belongs to the one declaration which contains it
                Set<JsonType> anonymousTypes = Collections.newSetFromMap(new IdentityHashMap<>());
                for (XsdElementDeclaration declaration : xsd.getElementDeclarations()) {
                    check(model, declaration, schema);
                    JsonType type = model.getType(declaration);
                    if (type.getName() == null) {
                        assertTrue(anonymousTypes.add(type), schema + ": " + declaration);
                    }
                }
            }
        }
    }

    private static void check(JsonModel model, XsdElementDeclaration declaration, String schema) {
        JsonType type = model.getType(declaration);
        String message = schema + ": " + declaration;
        if (declaration.getTypeName() != null) {
            assertEquals(declaration.getTypeName(), type.getName(), message);
        } else {
            assertNull(type.getName(), message);
            assertEquals(declaration.getLocalName(), type.getLocalName(), message);
        }
        for (XsdElementDeclaration child : declaration.getChildElements()) {
            JsonChild jsonChild = type.getChild(child.getName());
            if (child.isAbstract()) {
                assertFalse(jsonChild != null && jsonChild.declarations().contains(child), message);
                continue;
            }
            assertTrue(jsonChild.declarations().contains(child), message + "/" + child);
            assertEquals(declaration.isRequired(child.getName()), jsonChild.required(), message + "/" + child);
            if (model.getSettings().jsonStructure() == JsonStructure.SCHEMA_BASED) {
                assertEquals(declaration.isRepeatable(child.getName()),
                    jsonChild.cardinality() == Cardinality.ARRAY, message + "/" + child);
            }
            // every child type is in the model
            model.getType(child);
        }
        assertEquals(declaration.getAttributes().size(), type.getAttributes().size(), message);
    }

    @Test
    public void mods() throws Exception {
        JsonModel model = new JsonModel(getXsd("mods-3-8.xsd"), new SerializerSettings());
        Xsd xsd = model.getXsd();
        XsdElementDeclaration mods = xsd.getGlobalElementDeclaration(new XmlExpandedName("mods", MODS));
        JsonType modsType = model.getType(mods);
        assertEquals(new XmlExpandedName("modsDefinition", MODS), modsType.getName());
        // the unbounded choice: everything is an optional array, the order can change
        assertTrue(modsType.getChildren().stream()
            .allMatch(child -> !child.required() && child.cardinality() == Cardinality.ARRAY));
        assertTrue(modsType.hasOrder());

        JsonChild titleInfo = modsType.getChild(new XmlExpandedName("titleInfo", MODS));
        assertEquals(JsonKey.local("titleInfo"), titleInfo.key());
        // mods:titleInfo has the same type in mods:mods and mods:relatedItem
        JsonType relatedItem = model.getType(modsType.getChild(new XmlExpandedName("relatedItem", MODS))
            .declarations().getFirst());
        assertSame(model.getType(titleInfo.declarations().getFirst()),
            model.getType(relatedItem.getChild(new XmlExpandedName("titleInfo", MODS)).declarations().getFirst()));

        // mods:extension: mixed content with xs:any
        JsonType extension = model.getType(modsType.getChild(new XmlExpandedName("extension", MODS))
            .declarations().getFirst());
        assertTrue(extension.isMixed());
        assertTrue(extension.hasAny());
        assertFalse(extension.hasOrder());
    }

}
