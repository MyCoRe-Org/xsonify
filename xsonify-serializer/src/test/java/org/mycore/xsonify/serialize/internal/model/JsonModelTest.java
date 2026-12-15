package org.mycore.xsonify.serialize.internal.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.serialize.SerializerSettings;
import org.mycore.xsonify.serialize.SerializerSettings.FixedAttributeHandling;
import org.mycore.xsonify.serialize.SerializerSettings.JsonStructure;
import org.mycore.xsonify.serialize.SerializerSettings.PlainTextHandling;
import org.mycore.xsonify.serialize.SerializerSettings.PrefixHandling;
import org.mycore.xsonify.serialize.SerializerSettingsBuilder;
import org.mycore.xsonify.serialize.internal.model.JsonChild.Cardinality;
import org.mycore.xsonify.serialize.internal.model.JsonKey.PrefixRule;
import org.mycore.xsonify.serialize.internal.model.JsonType.Content;
import org.mycore.xsonify.serialize.internal.model.JsonType.TextForm;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

public class JsonModelTest {

    private static final String NS = "https://test.com/jsonModel";

    private static final String SN1 = "https://test.com/sameName1";

    private static final String SN2 = "https://test.com/sameName2";

    private static final String XML = "http://www.w3.org/XML/1998/namespace";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("jsonModelTest.xsd");
    }

    @Test
    public void roots() {
        JsonModel model = model(new SerializerSettings());
        List<XmlExpandedName> roots = model.getRoots().stream().map(root -> root.declaration().getName()).toList();
        assertTrue(roots.contains(name("document")));
        JsonRoot document = model.getRoots().stream()
            .filter(root -> root.declaration().getName().equals(name("document"))).findFirst().orElseThrow();
        assertEquals(JsonKey.local("document"), document.key());

        JsonModel retain = model(new SerializerSettingsBuilder()
            .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL).build());
        assertEquals(PrefixRule.DOCUMENT_OR_NONE, retain.getRoots().stream()
            .filter(root -> root.declaration().getName().equals(name("document"))).findFirst().orElseThrow()
            .key().prefixRule());
    }

    @Test
    public void children() {
        JsonModel model = model(new SerializerSettings());
        JsonType document = model.getType(global("document"));
        assertNull(document.getName());
        assertEquals(Content.ELEMENT_ONLY, document.getContent());
        assertEquals(List.of("author", "editor", "section", "note", "extension", "empty", "sameName", "sameName",
            "measure", "weight"),
            document.getChildren().stream().map(child -> child.name().local()).toList());

        JsonChild author = document.getChild(name("author"));
        assertEquals(JsonKey.local("author"), author.key());
        assertEquals(Cardinality.ARRAY, author.cardinality());
        assertTrue(author.required());

        JsonChild editor = document.getChild(name("editor"));
        assertEquals(Cardinality.SINGLE, editor.cardinality());
        assertFalse(editor.required());

        // the prefix tells the elements apart
        JsonChild sameName1 = document.getChild(new XmlExpandedName("sameName", SN1));
        JsonChild sameName2 = document.getChild(new XmlExpandedName("sameName", SN2));
        assertEquals(PrefixRule.DOCUMENT_OR_NONE, sameName1.key().prefixRule());
        assertNull(sameName1.key().fixedKey());
        assertTrue(sameName1.required());
        assertFalse(sameName2.required());
        assertEquals(List.of(sameName1, sameName2), document.getChildrenByLocalName("sameName"));
        assertEquals(List.of(author), document.getChildrenByLocalName("author"));
        assertTrue(document.getChildrenByLocalName("x").isEmpty());

        // measure and weight have the same type, only measure is nillable
        assertTrue(document.getChild(name("measure")).nillable());
        assertFalse(document.getChild(name("weight")).nillable());
        assertFalse(author.nillable());

        assertTrue(document.hasOrder());
        assertFalse(document.hasAny());
    }

    @Test
    public void namedTypes() {
        JsonModel model = model(new SerializerSettings());
        JsonType document = model.getType(global("document"));
        XsdElementDeclaration author = document.getChild(name("author")).declarations().getFirst();
        XsdElementDeclaration editor = document.getChild(name("editor")).declarations().getFirst();
        JsonType person = model.getType(author);
        assertSame(person, model.getType(editor));
        assertEquals(name("personType"), person.getName());
        assertEquals(1, model.getTypes().stream().filter(type -> name("personType").equals(type.getName())).count());

        JsonType age = model.getType(person.getChild(name("age")).declarations().getFirst());
        assertEquals(Content.SIMPLE, age.getContent());
        assertEquals(TextForm.VALUE, age.getTextForm());
        assertEquals(JsonPrimitive.NUMBER, age.getTextPrimitive());
        assertEquals(Cardinality.ARRAY, person.getChild(name("email")).cardinality());
        assertTrue(person.hasOrder());
    }

    @Test
    public void recursion() {
        JsonModel model = model(new SerializerSettings());
        XsdElementDeclaration section = model.getType(global("document")).getChild(name("section"))
            .declarations().getFirst();
        JsonType sectionType = model.getType(section);
        XsdElementDeclaration nested = sectionType.getChild(name("section")).declarations().getFirst();
        assertSame(sectionType, model.getType(nested));

        JsonType title = model.getType(sectionType.getChild(name("title")).declarations().getFirst());
        assertEquals(Content.SIMPLE_CONTENT, title.getContent());
        assertEquals(TextForm.OBJECT, title.getTextForm());
        assertEquals(JsonPrimitive.STRING, title.getTextPrimitive());
        // no other lang attribute: no prefix
        assertEquals(JsonKey.local("lang"), title.getAttribute(new XmlExpandedName("lang", XML)).key());
    }

    @Test
    public void attributes() {
        JsonModel model = model(new SerializerSettings());
        JsonType document = model.getType(global("document"));
        JsonAttribute sameAttribute = document.getAttribute(new XmlExpandedName("sameAttribute", SN1));
        assertEquals(PrefixRule.SCHEMA, sameAttribute.key().prefixRule());
        assertEquals(2, document.getAttributesByLocalName("sameAttribute").size());
        assertTrue(document.getAttributesByLocalName("x").isEmpty());
        assertEquals(JsonPrimitive.NUMBER, document.getAttribute(unqualified("version")).primitive());
        assertFalse(document.hasAnyAttribute());

        JsonType person = personType(model);
        JsonAttribute id = person.getAttribute(unqualified("id"));
        assertEquals(JsonKey.local("id"), id.key());
        assertTrue(id.required());
        assertEquals(JsonPrimitive.BOOLEAN, person.getAttribute(unqualified("active")).primitive());
        JsonAttribute kind = person.getAttribute(unqualified("kind"));
        assertTrue(kind.required());
        assertFalse(kind.omitted());
    }

    @Test
    public void omittedFixedAttributes() {
        for (FixedAttributeHandling handling : List.of(FixedAttributeHandling.OMIT_IN_JSON,
            FixedAttributeHandling.OMIT_FULLY)) {
            JsonModel model = model(new SerializerSettingsBuilder().fixedAttributeHandling(handling).build());
            JsonAttribute kind = personType(model).getAttribute(unqualified("kind"));
            assertTrue(kind.omitted());
            assertFalse(kind.required());
            assertTrue(personType(model).getAttribute(unqualified("id")).required());
        }
    }

    @Test
    public void retainPrefixes() {
        JsonModel model = model(new SerializerSettingsBuilder()
            .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
            .attributePrefixHandling(PrefixHandling.RETAIN_ORIGINAL).build());
        JsonType document = model.getType(global("document"));
        JsonChild author = document.getChild(name("author"));
        assertEquals(PrefixRule.DOCUMENT_OR_NONE, author.key().prefixRule());
        assertEquals(List.of(author), document.getChildrenByLocalName("author"));
        // qualified attributes keep the prefix of the document
        assertEquals(JsonKey.document("sameAttribute"),
            document.getAttribute(new XmlExpandedName("sameAttribute", SN1)).key());
        // unqualified attributes have no prefix, xml attributes the xml prefix
        assertEquals(JsonKey.local("id"), personType(model).getAttribute(unqualified("id")).key());
        JsonType title = model.getType(model.getType(document.getChild(name("section")).declarations().getFirst())
            .getChild(name("title")).declarations().getFirst());
        JsonKey lang = title.getAttribute(new XmlExpandedName("lang", XML)).key();
        assertEquals("xml:lang", lang.fixedKey());
        assertTrue(lang.matches("xml:lang"));
        assertFalse(lang.matches("lang"));
    }

    @Test
    public void jsonStructure() {
        JsonType enforce = model(new SerializerSettingsBuilder().jsonStructure(JsonStructure.ENFORCE_ARRAY).build())
            .getType(global("document"));
        assertEquals(Cardinality.ARRAY, enforce.getChild(name("editor")).cardinality());

        JsonType singleOrArray = model(new SerializerSettingsBuilder()
            .jsonStructure(JsonStructure.SINGLE_OR_ARRAY).build()).getType(global("document"));
        assertEquals(Cardinality.SINGLE_OR_ARRAY, singleOrArray.getChild(name("author")).cardinality());
        assertEquals(Cardinality.SINGLE, singleOrArray.getChild(name("editor")).cardinality());
    }

    @Test
    public void textForm() {
        JsonModel possible = model(new SerializerSettingsBuilder()
            .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE).build());
        assertEquals(TextForm.VALUE_OR_OBJECT, personType(possible).getTextForm());
        assertEquals(JsonPrimitive.STRING, personType(possible).getValuePrimitive());
        JsonType age = possible.getType(personType(possible).getChild(name("age")).declarations().getFirst());
        assertEquals(TextForm.VALUE, age.getTextForm());

        JsonModel wrap = model(new SerializerSettingsBuilder()
            .plainTextHandling(PlainTextHandling.ALWAYS_WRAP).build());
        JsonType wrappedAge = wrap.getType(personType(wrap).getChild(name("age")).declarations().getFirst());
        assertEquals(TextForm.OBJECT, wrappedAge.getTextForm());
    }

    @Test
    public void mixedAnyAndEmpty() {
        JsonModel model = model(new SerializerSettings());
        JsonType document = model.getType(global("document"));
        JsonType note = model.getType(document.getChild(name("note")).declarations().getFirst());
        assertTrue(note.isMixed());
        assertNull(note.getTextPrimitive());
        assertEquals(List.of(name("em")), note.getChildren().stream().map(JsonChild::name).toList());
        assertFalse(note.hasOrder());

        JsonType extension = model.getType(document.getChild(name("extension")).declarations().getFirst());
        assertEquals(Content.ELEMENT_ONLY, extension.getContent());
        assertTrue(extension.hasAny());
        assertTrue(extension.hasAnyAttribute());
        assertTrue(extension.hasOrder());

        JsonType empty = model.getType(document.getChild(name("empty")).declarations().getFirst());
        assertEquals(Content.EMPTY, empty.getContent());
        assertFalse(empty.hasOrder());
    }

    @Test
    public void unknownDeclaration() throws Exception {
        JsonModel model = model(new SerializerSettings());
        Xsd other = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        XsdElementDeclaration foreign = other.getGlobalElementDeclarations().iterator().next();
        assertThrows(IllegalArgumentException.class, () -> model.getType(foreign));
    }

    /**
     * The same name declared twice in a content model: the first declaration if both have the same type, otherwise
     * none (ambiguous).
     */
    @Test
    public void repeatedDeclarations() throws Exception {
        Xsd repeated = XsdUtil.getXsdFromResource("repeatedElementTest.xsd");
        JsonModel model = new JsonModel(repeated, new SerializerSettings());
        String ns = "https://test.com/repeated";
        XmlExpandedName a = new XmlExpandedName("a", ns);

        JsonChild same = model.getType(repeated.getGlobalElementDeclaration(new XmlExpandedName("root", ns)))
            .getChild(a);
        assertEquals(2, same.declarations().size());
        assertSame(same.declarations().getFirst(), same.declaration());

        JsonChild different = model.getType(repeated.getGlobalElementDeclaration(new XmlExpandedName("invalid", ns)))
            .getChild(a);
        assertEquals(2, different.declarations().size());
        assertNull(different.declaration());
    }

    @Test
    public void undeclaredTextForm() {
        assertEquals(TextForm.VALUE_OR_OBJECT, model(new SerializerSettingsBuilder()
            .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE).build()).getUndeclaredTextForm());
        assertEquals(TextForm.OBJECT, model(new SerializerSettingsBuilder()
            .plainTextHandling(PlainTextHandling.SIMPLIFY_SIMPLETYPE).build()).getUndeclaredTextForm());
        assertEquals(TextForm.OBJECT, model(new SerializerSettingsBuilder()
            .plainTextHandling(PlainTextHandling.ALWAYS_WRAP).build()).getUndeclaredTextForm());
    }

    @Test
    public void keys() {
        assertTrue(JsonKey.local("a").matches("a"));
        assertFalse(JsonKey.local("a").matches("p:a"));
        JsonKey document = JsonKey.document("a");
        assertTrue(document.matches("p:a"));
        assertFalse(document.matches("a"));
        assertFalse(document.matches(":a"));
        JsonKey schema = JsonKey.schema(List.of("s"), "a");
        assertTrue(schema.matches("p:a"));
        assertFalse(schema.matches("a"));
        JsonKey documentOrNone = JsonKey.documentOrNone("a");
        assertTrue(documentOrNone.matches("a"));
        assertTrue(documentOrNone.matches("p:a"));
        assertFalse(documentOrNone.matches("p:b"));
        assertThrows(IllegalArgumentException.class, () -> new JsonKey(List.of("p"), "a", PrefixRule.NONE));
        assertThrows(IllegalArgumentException.class, () -> new JsonKey(List.of(), "a", PrefixRule.FIXED));
        assertThrows(IllegalArgumentException.class, () -> new JsonKey(List.of("p"), "a", PrefixRule.DOCUMENT));
    }

    /**
     * The model builds the keys of a document's elements and attributes, xml2json writes them.
     */
    @Test
    public void toKey() {
        Namespace documentNs = Namespace.getNamespace("attns0", "https://test.com/a");
        Element element = new Element("e", documentNs);
        Namespace defaultNs = Namespace.getNamespace("https://test.com/a");

        assertEquals("a", JsonKey.local("a").toKey(documentNs, element));
        assertEquals("xml:a", JsonKey.fixed("xml", "a").toKey(Namespace.XML_NAMESPACE, element));
        assertEquals("attns0:a", JsonKey.document("a").toKey(documentNs, element));
        assertEquals("attns0:a", JsonKey.documentOrNone("a").toKey(documentNs, element));
        assertEquals("a", JsonKey.documentOrNone("a").toKey(defaultNs, new Element("a", defaultNs)));

        // the schema's prefix if the document doesn't bind it to another namespace
        assertEquals("s:a", JsonKey.schema(List.of("s"), "a").toKey(documentNs, element));
        // the document's prefix if the schema uses it as well, or if the schema binds no prefix
        assertEquals("attns0:a", JsonKey.schema(List.of("s", "attns0"), "a").toKey(documentNs, element));
        assertEquals("attns0:a", JsonKey.schema(List.of(), "a").toKey(documentNs, element));
        // the next prefix of the schema if the document binds the first one to another namespace
        element.addNamespaceDeclaration(Namespace.getNamespace("s", "https://test.com/other"));
        assertEquals("t:a", JsonKey.schema(List.of("s", "t"), "a").toKey(documentNs, element));
        // the document's prefix if it binds all of them to other namespaces
        assertEquals("attns0:a", JsonKey.schema(List.of("s"), "a").toKey(documentNs, element));
    }

    private static JsonType personType(JsonModel model) {
        return model.getType(model.getType(global("document")).getChild(name("author")).declarations().getFirst());
    }

    private static JsonModel model(SerializerSettings settings) {
        return new JsonModel(xsd, settings);
    }

    private static XsdElementDeclaration global(String localName) {
        return xsd.getGlobalElementDeclaration(name(localName));
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, NS);
    }

    private static XmlExpandedName unqualified(String localName) {
        return new XmlExpandedName(localName, "");
    }

}
