package org.mycore.xsonify.xsd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mycore.xsonify.xml.XmlExpandedName;

/**
 * Tests which child elements and attributes are required, and the type names of the declarations.
 */
public class XsdContentModelTest {

    private static final String XS = "http://www.w3.org/2001/XMLSchema";

    private static Xsd xsd;

    @BeforeAll
    public static void loadXsd() throws Exception {
        xsd = XsdUtil.getXsdFromResource("contentModelTest.xsd");
    }

    @Test
    public void sequence() {
        XsdElementDeclaration sequence = global("sequence");
        assertTrue(sequence.isRequired(name("a")));
        assertFalse(sequence.isRequired(name("b")));
        // in an optional group
        assertFalse(sequence.isRequired(name("c")));
        // repeatable and required
        assertTrue(sequence.isRequired(name("d")));
        assertTrue(sequence.isRepeatable(name("d")));
        assertTrue(sequence.hasAny());
        // not a child at all
        assertFalse(sequence.isRequired(name("x")));
    }

    @Test
    public void choice() {
        XsdElementDeclaration choice = global("choice");
        // in every branch
        assertTrue(choice.isRequired(name("a")));
        // only in some branches
        assertFalse(choice.isRequired(name("b")));
        assertFalse(choice.isRequired(name("c")));

        XsdElementDeclaration unboundedChoice = global("unboundedChoice");
        assertFalse(unboundedChoice.isRequired(name("a")));
        assertFalse(unboundedChoice.isRequired(name("b")));
        assertTrue(unboundedChoice.isRepeatable(name("a")));

        assertFalse(global("optionalChoice").isRequired(name("a")));
    }

    @Test
    public void all() {
        XsdElementDeclaration all = global("all");
        assertTrue(all.isRequired(name("a")));
        assertFalse(all.isRequired(name("b")));
    }

    @Test
    public void groupReference() {
        XsdElementDeclaration groupRef = global("groupRef");
        assertTrue(groupRef.isRequired(name("a")));
        // the second, optional reference makes it repeatable
        assertTrue(groupRef.isRepeatable(name("a")));
    }

    @Test
    public void empty() {
        XsdElementDeclaration empty = global("empty");
        assertTrue(empty.getChildElements().isEmpty());
        assertFalse(empty.isRequired(name("a")));
        assertNull(empty.getTypeName());
    }

    @Test
    public void extension() {
        XsdElementDeclaration author = global("author");
        assertEquals(List.of("name", "nick", "affiliation"),
            author.getChildElements().stream().map(XsdElementDeclaration::getLocalName).toList());
        assertTrue(author.isRequired(name("name")));
        assertFalse(author.isRequired(name("nick")));
        assertTrue(author.isRequired(name("affiliation")));
    }

    @Test
    public void requiredAttributes() {
        Map<String, Boolean> person = required(global("person"));
        assertEquals(Map.of("id", true, "lang", false), person);
        // inherited attributes keep their use
        Map<String, Boolean> author = required(global("author"));
        assertEquals(Map.of("id", true, "lang", false, "role", true), author);
    }

    @Test
    public void typeName() {
        assertEquals(name("personType"), global("person").getTypeName());
        assertEquals(name("authorType"), global("author").getTypeName());
        assertNull(global("sequence").getTypeName());
        XsdElementDeclaration a = global("sequence").getChildElements(name("a")).getFirst();
        assertEquals(new XmlExpandedName("string", XS), a.getTypeName());
    }

    @Test
    public void nillable() {
        assertTrue(global("nillable").isNillable());
        assertFalse(global("person").isNillable());
    }

    private static Map<String, Boolean> required(XsdElementDeclaration element) {
        return element.getAttributes().stream()
            .collect(Collectors.toMap(XsdAttributeDeclaration::getLocalName, XsdAttributeDeclaration::isRequired));
    }

    private static XsdElementDeclaration global(String localName) {
        return xsd.getGlobalElementDeclaration(name(localName));
    }

    private static XmlExpandedName name(String localName) {
        return new XmlExpandedName(localName, "");
    }

}
