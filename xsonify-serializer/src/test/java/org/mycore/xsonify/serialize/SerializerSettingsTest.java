package org.mycore.xsonify.serialize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings.EmptyValueHandling;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.MixedContentHandling;
import org.mycore.xsonify.serialize.SerializerSettings.NamespaceDeclaration;

public class SerializerSettingsTest {

    @Test
    public void builderStartsWithDefaults() {
        assertEquals(new SerializerSettings(), SerializerSettings.builder().build());
        assertEquals(new SerializerStyle(), SerializerStyle.builder().build());
    }

    @Test
    public void toBuilderKeepsSettings() {
        SerializerSettings settings = SerializerSettings.builder()
            .omitRootElement(false)
            .namespaceDeclaration(NamespaceDeclaration.ADD)
            .build();
        assertEquals(settings, settings.toBuilder().build());
        SerializerSettings changed = settings.toBuilder().jsonStructure(JsonStructure.ENFORCE_ARRAY).build();
        assertFalse(changed.omitRootElement());
        assertEquals(NamespaceDeclaration.ADD, changed.namespaceDeclaration());
        assertEquals(JsonStructure.ENFORCE_ARRAY, changed.jsonStructure());

        SerializerStyle style = SerializerStyle.builder().attributePrefix("_").textKey("#text").build();
        assertEquals(style, style.toBuilder().build());
        assertEquals("_", style.attributePrefix());
        assertEquals("#text", style.textKey());
        assertEquals(new SerializerStyle().orderKey(), style.orderKey());
    }

    @Test
    public void forms() {
        SerializerSettings expected = SerializerSettings.builder()
            .mixedContentHandling(MixedContentHandling.UTF_8_ENCODING)
            .fixedAttributeHandling(FixedAttributeHandling.OMIT_IN_JSON)
            .emptyValueHandling(EmptyValueHandling.OMIT_OPTIONAL)
            .build();
        assertEquals(expected, SerializerSettings.forms());
    }

    @Test
    public void nullIsRejected() {
        assertThrows(NullPointerException.class, () -> SerializerSettings.builder().jsonStructure(null).build());
        assertThrows(NullPointerException.class, () -> SerializerStyle.builder().textKey(null).build());
    }

}
