# xsonify-xsd

The **XSD API** module in **xsonify** loads XML Schema Definition (XSD) files and gives access to the declarations of the
elements and attributes which can appear in a document: their content models, attributes and simple types. The
serializer uses it to decide how XML is turned into JSON and back.

The schemas are loaded with [Apache Xerces-J](https://xerces.apache.org/xerces2-j/) (see below), which resolves
imports, includes, redefines, references, type derivations, groups and substitution groups.

## Main Classes

### `XsdParser`

Loads a schema with an `EntityResolver`, which resolves the schema locations (e.g. an XML catalog), and creates an
`Xsd`. Errors in the schema, such as unresolvable references or invalid derivations, are fatal and lead to an
`XsdParseException`.

### `Xsd`

The loaded schema. It is immutable and can be shared between threads. It provides:

- **Global element declarations**: `getGlobalElementDeclaration(XmlExpandedName)`, `getGlobalElementDeclarations()`.
- **All element declarations** which can appear in a document, global and local: `getElementDeclarations()`.
- **Resolution** of the elements of a document top-down: `resolveRootDeclaration`, `resolveChildDeclaration`,
  `resolveAttributeDeclaration`, or a whole path with `resolveDeclarationPath(XmlPath)`. They throw
  `XsdAnyException` if the element or attribute is only allowed by `xs:any` or `xs:anyAttribute`,
  `XsdNoSuchNodeException` if it isn't allowed at all.
- **Namespaces** the schema documents declare: `collectNamespaces()`, `collectNamespaces(prefix)`, and the prefixes
  bound to a namespace: `getPrefixes(uri)`.
- **The locations of the schema documents**, starting with the root document: `getDocumentLocations()`.

### `XsdElementDeclaration`

An element declaration with its child elements (in the order of the content model, including the members of
substitution groups), its attributes, whether it has mixed or simple content, and the simple type of its text content.
For each child it tells whether it is repeatable (`isRepeatable`) and whether every valid instance contains it
(`isRequired`); both take the whole content model into account, e.g. a child of an `xs:choice` is only required if every
branch requires it. It also tells whether the element is abstract or nillable, and the name of its type (`getTypeName`, null for
anonymous types).

### `XsdAttributeDeclaration`, `XsdSimpleTypeDefinition`

An attribute with its simple type, fixed value and whether it is required; a simple type with its variety (atomic, list,
union), base, item and member types, its enumeration (`getEnumeration`) and the facets length, minLength, maxLength,
minInclusive, maxInclusive, minExclusive and maxExclusive (`getFacet`), each in effect for the type: set by the type or
inherited, including the bounds of built-in types like `xs:byte`. Also its patterns (`getPatterns`, one per
derivation step), its `xs:whiteSpace` facet (`getWhiteSpace`, applied to a value by `normalize`), and whether a value is valid with all facets
(`isValid`).

### `XsdRegex`

Translates the regular expressions of `xs:pattern` into regular expressions of ECMAScript (with the `u` flag, also
valid for `java.util.regex`), the dialect of the `pattern` keyword of JSON Schema. It follows what Xerces checks,
e.g. the Unicode blocks of XML Schema 1.0; see its Javadoc for the details and limits.

### `XsdValidator`

Validates a JDOM document against an `Xsd` with Xerces, using the loaded schema (nothing is loaded again, also not
from `xsi:schemaLocation`). Each error (`XsdValidationError`) has the code of Xerces (e.g. `cvc-pattern-valid`), the
arguments of its message, the English message, and the node it belongs to: the element, its text, or one of its
attributes. A JSON client can show the error at the field the node came from, see
`Json2XmlSerializer.serializeWithSources` in xsonify-serializer. A missing child belongs to its parent, an `xs:IDREF`
without its `xs:ID` to the root element (Xerces checks the references at the end of the document). An invalid value
gives one error, with the reason (e.g. the pattern it fails); the error Xerces adds after it (`cvc-attribute.3`,
`cvc-type.3.1.3`, `cvc-complex-type.2.2`) is left out. That one names the attribute or element, the whole value and the
declared type, where the reason can have only the invalid item of a list and the built-in type it failed (`integer`
for an `xs:int`): a client building its own messages takes the value from the node and the type from the schema.

```java
XsdValidator validator = new XsdValidator(xsd); // can be shared between threads
for (XsdValidationError error : validator.validate(document)) {
    System.out.println(error.target() + " " + error.element().getName() + ": " + error.message());
}
```

## Example Usage

```java
import org.jdom2.Namespace;
import org.mycore.xsonify.xml.XmlExpandedName;
import org.mycore.xsonify.xml.XmlPath;
import org.mycore.xsonify.xsd.Xsd;
import org.mycore.xsonify.xsd.XsdElementDeclaration;
import org.mycore.xsonify.xsd.XsdUtil;

import java.util.List;
import java.util.Map;

public class XsdExample {
    public static void main(String[] args) throws Exception {
        // load the xsd from a resource
        Xsd xsd = XsdUtil.getXsdFromResource("path/to/schema.xsd");
        // or by catalog
        xsd = XsdUtil.getXsdFromCatalog("mods-3-8.xsd");

        System.out.println("Target Namespace: " + xsd.getTargetNamespace());

        // a global element and its children
        String mods = "http://www.loc.gov/mods/v3";
        XsdElementDeclaration root = xsd.getGlobalElementDeclaration(new XmlExpandedName("mods", mods));
        root.getChildElements().forEach(child -> System.out.println("Child: " + child.getName()));

        // the declarations of a path
        Namespace ns = Namespace.getNamespace("mods", mods);
        List<XsdElementDeclaration> path = xsd.resolveDeclarationPath(
            XmlPath.of("/mods:mods/mods:titleInfo/mods:title", Map.of("mods", ns)));
        System.out.println("Type of title: " + path.getLast().getSimpleContentType());
    }
}
```

## Apache Xerces-J

xsonify-xsd uses the XML Schema component model (XSModel) of Xerces-J 2.12.2. The JDK contains an internal copy of
Xerces, but doesn't export its XSModel.

The jar of xsonify-xsd embeds Xerces-J, relocated to the package `org.mycore.xsonify.xsd.internal.xerces`, which the
module doesn't export. So it doesn't depend on `xerces:xercesImpl`, and an application gets no second JAXP
implementation on its classpath: the JDK's XML parsers stay in use, with their security settings
(`XMLConstants.ACCESS_EXTERNAL_*`) and limits. The embedded copy has no `META-INF/services` registrations and no
`org.w3c.dom.html` (which would clash with the module `jdk.xml.dom`); its code is unchanged. The license, notice and
readme of Xerces-J are in `META-INF/xerces` of the jar.

## Limitations

- **`xs:redefine`** of components which the redefined document only includes is ignored by Xerces: the redefinition
  applies only to components declared in the redefined document itself. Schemas which redefine each other (A redefines
  B, B redefines A) are rejected.
- **One schema document per namespace**: if a namespace is imported from several schema locations, Xerces reads only
  the first one, like the JDK's schema validation does. References to components of the other documents are schema
  errors. Map all locations of a namespace to one schema document in the catalog, as MyCoRe does for xlink and xml.
  (The parser of xsonify 1.x merged such documents.)
- **Element Declarations Consistent** is not checked (`schema-full-checking` is off, which also skips the expensive
  checks of the Unique Particle Attribution). Two same-named child elements with different types are reported by
  `resolveChildDeclaration` with an `XsdAmbiguousNodeException`.
