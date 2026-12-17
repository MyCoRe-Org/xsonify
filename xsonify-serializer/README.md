# xsonify-serializer

The xsonify Serializer Module provides functionality to convert between XML and JSON formats based on an XML Schema
Definition (XSD). It ensures that the serialization and deserialization processes adhere to the rules and structures
defined in the XSD, preserving data integrity and facilitating data interchange between systems.

JSON is represented with [Jackson](https://github.com/FasterXML/jackson) 2 (`com.fasterxml.jackson.databind`), e.g.
the serializers read and return an `ObjectNode`. These types are part of the API, so xsonify 2.x stays on Jackson 2.
Jackson 3 moved to other packages (`tools.jackson`); moving to it would be a new major version of xsonify.

## Table of Contents

- [Usage](#usage)
    - [XML to JSON Serialization](#xml-to-json-serialization)
    - [JSON to XML Serialization](#json-to-xml-serialization)
    - [Errors as JSON Pointers](#errors-as-json-pointers)
    - [JSON Schema](#json-schema)
- [Configuration](#configuration)
    - [SerializerSettings](#serializersettings)
    - [SerializerStyle](#serializerstyle)
- [Data Types](#data-types)
- [Migrating to 2.0](#migrating-to-20)

## Usage

### XML to JSON Serialization

To convert an XML document to JSON:

```java
// load xml (JDOM2)
URL resource = getResource("/my.xml");
Document xmlDocument = new SAXBuilder().build(resource);

// load xsd - by catalog
String schemaLocation = XsdUtil.getXsdSchemaLocation(xmlDocument);
Xsd xsd = XsdUtil.getXsdFromCatalog(schemaLocation);
// load xsd - or with any entity resolver
Xsd xsd = new XsdParser(entityResolver).parse("my.xsd");

// create xml2json serializer
Xml2JsonSerializer xml2jsonSerializer = new Xml2JsonSerializer(xsd, settings);

// serialize to json
ObjectNode serializedJson = xml2jsonSerializer.serialize(xmlDocument);

// output
System.out.println(serializedJson.toPrettyString());
```

### JSON to XML Serialization

The default settings omit the root name from JSON. Configure the root and any default namespace bindings when creating
the serializer. Use the same settings and style in both directions: create the serializer from the other one, so it
shares its schema, settings and style.

```java
XmlName rootName = XmlName.of(xmlDocument.getRootElement());
Json2XmlSerializer.Options options = Json2XmlSerializer.Options.withRootName(rootName, List.of());
Json2XmlSerializer json2xmlSerializer = new Json2XmlSerializer(xml2jsonSerializer, options);
// or with schema, settings and style
Json2XmlSerializer json2xmlSerializer = new Json2XmlSerializer(xsd, settings, style, options);

Document serializedXml = json2xmlSerializer.serialize(serializedJson);
System.out.println(new XMLOutputter(Format.getPrettyFormat()).outputString(serializedXml));
```

Use `Options.withRootLocalName("mods", namespaces)` to resolve the root namespace from the schema, or
`Options.inferRoot(namespaces)` when the JSON contains the root wrapper (`omitRootElement(false)`).
The namespace list is copied. A configured serializer can be shared across threads.

When migrating from the setter API, pass the former `setRootName` or `setRootLocalName` argument to the corresponding
option factory and pass the former `setNamespaces` or `addNamespace` values as the namespace list.

### Errors as JSON Pointers

A client which edits the JSON, e.g. a form, needs the errors of the resulting XML at the fields they belong to.
`serializeWithSources` keeps where in the JSON each node of the document comes from, as a JSON Pointer (RFC 6901),
e.g. `/titleInfo/0/@lang`. Together with `XsdValidator` of xsonify-xsd:

```java
Json2XmlResult result = json2xmlSerializer.serializeWithSources(json);
for (XsdValidationError error : new XsdValidator(xsd).validate(result.document())) {
    String pointer = result.pointerOf(error); // e.g. "/code/1", "/title/@lang", "/title/$"
    // send pointer, error.code(), error.arguments() and error.message() to the client
}
```

An error of the text points to the text key (`/title/$`) if the text is in an object, or to the mixed content
(`$content`, its only text if it has one); an error of an element (e.g. a missing child) to the element's object, an
`xs:IDREF` without its `xs:ID` to the root. Nodes without a value of their own point to the nearest value: a restored
fixed attribute to its element, the elements of mixed content written as a string to the string. JSON Forms shows
such errors at their fields with its `additionalErrors` (`instancePath` is the pointer).

Errors of json2xml itself carry a pointer too, if they are at a value: `SerializationException.getJsonPointer()`.

### JSON Schema

`JsonSchemaGenerator` generates a [JSON Schema](https://json-schema.org/) (draft 2020-12) of the JSON XML to JSON
writes. Create it from the serializer whose output it describes, so both use the same schema, settings and style:

```java
JsonSchemaGenerator generator = new JsonSchemaGenerator(xml2jsonSerializer);
// documents with any root element of the schema
ObjectNode jsonSchema = generator.generate();
// documents with a given root element
ObjectNode modsSchema = generator.generate(new XmlExpandedName("mods", "http://www.loc.gov/mods/v3"));
```

Types used more than once are defined under `$defs`, recursive types are referenced with `$ref`. The names of the
definitions can change when the XML schema changes, so don't reference them from outside the generated schema. The
root element is described inline at the root of the schema, not by a `$ref`, so clients which don't resolve a
reference there (like the testers of JSON Forms) find its properties; the root is always `"type": "object"`, with one
`anyOf` alternative per root element if there are several. The schema checks keys, single values and arrays, required keys, JSON types, enumerations, fixed values, ranges,
lengths and patterns. Patterns (`xs:pattern`) are translated into regular expressions of ECMAScript (`XsdRegex` in
xsonify-xsd), so validators like Ajv in the browser check them; a pattern which can't be translated is left out.
A value which is a number, or a string where there is no JSON number (`INF` of `xs:double`, `true` of an `xs:boolean`
member of a union of numbers), has `"type": ["number", "string"]` instead of alternatives (`anyOf`), which forms render
as a choice: Ajv in strict mode needs the option `allowUnionTypes: true` for it.

The JSON Schema describes the output of XML to JSON for valid documents, not everything JSON to XML accepts: JSON to
XML is more lenient, e.g. it finds an element by its local name whether the key has a prefix or not. Some parts are
checked loosely or not at all:

- parts which depend on the document: keys with the prefix the document uses, a value which is single or an array
  (`SINGLE_OR_ARRAY`), a value which is plain or an object (`SIMPLIFY_IF_POSSIBLE`), namespace declarations and the
  order key,
- content of `xs:any` and attributes of `xs:anyAttribute`,
- patterns of lists; categories like `\p{L}` use the Unicode version of the validator, Xerces an older one,
- unions whose values are strings are one pattern with an alternative per member (e.g. `xml:lang`: a language or
  `""`); if a member has no pattern or enumeration (like `xs:string` or `xs:date`), a length facet, or values of
  another JSON type, the union takes any string. So does a union with a pattern of its own whose members don't all
  collapse whitespace: Xerces checks the content of an element with collapsed whitespace, XML to JSON keeps it,
- enumerations of strings XML Schema doesn't compare as text, like `xs:hexBinary` (`0a` equals `0A`), `xs:date` or
  `xs:QName`: any string is valid,
- whitespace in JSON not written by XML to JSON: XML to JSON normalizes values by their `xs:whiteSpace` facet (see
  [Data Types](#data-types)), so a value like `" de "` only occurs in hand-written JSON. Patterns of types which
  collapse whitespace allow it around the value, as XML Schema does; enumerations and lengths don't,
- default and fixed values of elements: an empty element with one is valid, but its empty string can fail the checks
  of its type,
- empty arrays: the array of an optional repeatable element can be empty, as a form leaves it when its last item is
  removed. XML to JSON never writes one; JSON to XML writes no element for it, as for a missing key.

See the Javadoc of `JsonSchemaGenerator` for the details.

## Configuration

### SerializerSettings

`SerializerSettings` allows you to customize the serialization process. You can configure how namespaces, prefixes, text
content, and other aspects are handled.

#### Available Settings

- **omitRootElement**: (boolean) Whether to omit the root element in the JSON output. Default is `true`.
- **namespaceDeclaration**: Determines how namespaces are represented.
    - `ADD`: Include namespace declarations in the JSON.
    - `OMIT`: Exclude namespace declarations.
    - `ADD_IF_XS_ANY`: Include namespace declarations only for `xs:any` content.
- **elementPrefixHandling**: Strategy for handling prefixes in element names.
    - `RETAIN_ORIGINAL`: Keep prefixes as in the source XML.
    - `OMIT_IF_NO_CONFLICT`: Omit prefixes if there are no naming conflicts.
- **attributePrefixHandling**: Strategy for handling prefixes in attribute names (same options as
  `elementPrefixHandling`). With `OMIT_IF_NO_CONFLICT`, a declared attribute that keeps its prefix because of a
  conflict gets the prefix the schema documents bind to its namespace, e.g. `xlink:type` for `attns0:type`. JSON to
  XML resolves this prefix from the schema, so the JSON needs no namespace declaration for it. The document's prefix
  is kept if the schema documents don't bind the namespace to a prefix, or if the document binds the schema's prefix
  to another namespace.
- **jsonStructure**: Determines how child elements are represented.
    - `ENFORCE_ARRAY`: Always use arrays for child elements.
    - `SINGLE_OR_ARRAY`: Use arrays when there are multiple children.
    - `SCHEMA_BASED`: Decide based on the XSD schema definitions.
- **plainTextHandling**: How to handle plain text content.
    - `ALWAYS_WRAP`: Always wrap text content.
    - `SIMPLIFY_SIMPLETYPE`: Simplify if it's an `xs:simpleType`.
    - `SIMPLIFY_IF_POSSIBLE`: Simplify when possible.
- **mixedContentHandling**: How to handle mixed content.
    - `UTF_8_ENCODING`: Write the mixed content as an XML string, with its whitespace unchanged. The string declares
      the namespaces it uses, including `xmlns=""` on elements without namespace, so it can be parsed on its own.
    - `JSON_CONVERSION`: Convert mixed content to JSON.
- **additionalNamespaceDeclarationStrategy**: Strategy for namespace declarations in XML output.
    - `NONE`: No special handling.
    - `MOVE_TO_ROOT`: Move declarations to the root element.
    - `MOVE_TO_COMMON_ANCESTOR`: Move declarations to the nearest common ancestor.
- **xsAnyNamespaceStrategy**: How to apply namespaces for `xs:any` content.
    - `USE_EMPTY`: Use an empty namespace.
    - `USE_PARENT`: Use the parent element's namespace.
- **fixedAttributeHandling**: Handling of fixed attributes.
    - `KEEP_ORIGINAL`: Keep attributes as they are.
    - `OMIT_FULLY`: Remove fixed attributes entirely.
    - `OMIT_IN_JSON`: Remove from JSON but restore in XML.
- **emptyValueHandling**: How JSON to XML handles empty values, e.g. those a cleared form field leaves behind.
    - `KEEP`: Write empty elements and attributes (default).
    - `OMIT_OPTIONAL`: Leave out optional empty attributes and empty child elements, unless the parent needs them.
      Whitespace alone is empty too in mixed content and for types which collapse whitespace, like `xs:token`.

#### Example Usage

Settings are created with a builder, starting from the defaults or from other settings:

```java
SerializerSettings settings = SerializerSettings.builder()
    .omitRootElement(false)
    .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
    .namespaceDeclaration(NamespaceDeclaration.ADD)
    .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)
    .jsonStructure(JsonStructure.SCHEMA_BASED)
    .attributePrefixHandling(PrefixHandling.OMIT_IF_NO_CONFLICT)
    .mixedContentHandling(MixedContentHandling.UTF_8_ENCODING)
    .build();

SerializerSettings withArrays = settings.toBuilder().jsonStructure(JsonStructure.ENFORCE_ARRAY).build();
```

#### Settings for Form Editing

`SerializerSettings.forms()` returns settings for JSON edited in a form built from the JSON Schema, e.g. with
JSON Forms. Every key has one shape, fixed attributes aren't in the JSON (JSON to XML restores them), mixed content
is one string with its XML, and JSON to XML leaves out the empty values cleared fields leave behind. Use the same settings for XML to JSON, JSON to XML and the
JSON Schema.

### SerializerStyle
SerializerStyle defines stylistic aspects of the JSON output, such as prefixes and keys used for attributes and text content.

#### Available Styles
- **attributePrefix:** Prefix for attributes (default is "@").
- **xmlnsPrefix:** Prefix for namespace declarations (default is "@xmlns").
- **textKey:** Key used for text content (default is "$").
- **mixedContentKey:** Key used for mixed content (default is "$content").
- **mixedContentElementNameKey:** Key for element names in mixed content (default is "$name").
- **orderKey:** Key for the names of the child elements in document order (default is "$order").
  Children are grouped by name in json. If the grouping changes their order, the parent gets this key, so the
  original order can be restored:
  `{"$order": ["topic", "geographic", "topic"], "topic": ["a", "c"], "geographic": ["b"]}`.
  When converting json to xml, names without a remaining element are skipped and elements missing in the
  order are appended.

```java
SerializerStyle style = SerializerStyle.builder()
    .attributePrefix("@attr_")
    .xmlnsPrefix("@ns_")
    .textKey("_text")
    .mixedContentKey("_content")
    .mixedContentElementNameKey("_element")
    .orderKey("_order")
    .build();
```

## Data Types

XML to JSON writes the values of elements and attributes as JSON numbers or booleans if the schema declares a
numeric type (`xs:int`, `xs:decimal`, `xs:double`, ...) or `xs:boolean`; every other value is a JSON string.

JSON keeps the value, not its lexical form. JSON to XML therefore writes the canonical form, so a round trip can
change the text while the value stays the same for the schema:

- leading zeros and a plus sign are lost: `<part order="0052">` becomes `"@order": 52` and `order="52"`,
- `1` and `0` of `xs:boolean` become `true` and `false`.

XML to JSON writes a value as XML Schema sees it, with its whitespace normalized by the `xs:whiteSpace` facet of
its type, for elements and attributes alike:

- `collapse` (`xs:token`, `xs:language`, `xs:NCName`, `xs:anyURI`, numbers, dates, lists, ...): whitespace at the
  start and the end is removed, runs of whitespace become one space: `<code> doi </code>` becomes `"code": "doi"`,
- `replace` (`xs:normalizedString`): tabs and line breaks become spaces,
- `preserve` (`xs:string`): the value is kept as it is, so `<nonSort>Die </nonSort>` keeps its space.

A union is normalized by the first member type the value is valid for. The attributes the XML specifications define,
like `xml:lang`, collapse whitespace. Whitespace which is content is kept: the text of mixed content (also as an XML
string, `UTF_8_ENCODING`) and the values of `xs:any` content and of attributes without declaration. Whitespace between
the child elements of element-only content, and of `xs:any` content outside of mixed content, is formatting and not
written (see [Text in xs:any Content](#text-in-xsany-content)). For content described by the schema, a round trip
therefore only loses whitespace the schema ignores, so enumerations, lengths and patterns of the JSON Schema check the
same value as XML Schema.

Values without a JSON representation, like `INF`, `-INF` and `NaN` of `xs:double`, or values that don't match their
type, are kept as JSON strings.

The value of a list type (`xs:list`, `xs:NMTOKENS`, `xs:IDREFS`, ...) is a JSON array of its items, each typed like
a single value: `<sizes values="1 2 3"/>` becomes `"@values": [1, 2, 3]`. JSON to XML separates the items by a space.
A union type with a list member is a JSON string.

An element with `xsi:nil="true"` and no other attribute is `null`: `<measure xsi:nil="true"/>` becomes
`"measure": null`, and JSON to XML writes `null` back as `xsi:nil="true"`. If the element has other attributes, it is
an object with `"@xsi:nil": true`. JSON to XML rejects `null` for an element that is not nillable; content of `xs:any`
has no declaration and may always be `null`. If the JSON has to keep a namespace declaration of the element, for
example on the topmost element of `xs:any` content, it is an object as well.

### Text in xs:any Content

An element in `xs:any` content has no type, so xsonify can't know whether it has mixed content. Outside of mixed
content it is written as an object, with one key for all its text. If it has text and child elements, the position of
the text is lost, and JSON to XML writes the text before the child elements. Whitespace between two child elements is
lost completely:

| XML                                | JSON                                                    | XML after a round trip            |
|------------------------------------|---------------------------------------------------------|-----------------------------------|
| `<p>An <b>Open</b> Source</p>`     | `"p": { "$": "An  Source", "b": { "$": "Open" } }`      | `<p>An  Source<b>Open</b></p>`    |
| `<p><b>Open</b> <i>Source</i></p>` | `"p": { "b": { "$": "Open" }, "i": { "$": "Source" } }` | `<p><b>Open</b><i>Source</i></p>` |

If the element which contains the `xs:any` is declared with `mixed="true"`, like `mods:extension` and
`mods:accessCondition`, its whole content is written as mixed content and nothing of this is lost. Use this for
`xs:any` content with running text, e.g. XHTML.

## Migrating to 2.0

- The package `org.mycore.xsonify.serialize.detector` was removed: `XsdJsonPrimitiveDetector`,
  `XsdPrefixConflictDetector` and `XsdDetectorException`. The serializers and the JSON Schema generator share one
  description of the JSON instead, in `org.mycore.xsonify.serialize.internal.model`. That package isn't API, also
  when xsonify is used on the class path. To share the description, create a serializer or the generator from
  another one, e.g. `new Json2XmlSerializer(xml2jsonSerializer, options)` or
  `new JsonSchemaGenerator(xml2jsonSerializer)`.
- `SerializerBase` is sealed: its only subclasses are `Xml2JsonSerializer` and `Json2XmlSerializer`, which are both
  final. Its constructors and the methods `settings()` and `style()` are no longer accessible outside the package.
- JSON written by xsonify 1.x isn't supported: convert the XML again with 2.0. The `$index` key of 1.1 is no longer
  read, and an array of strings for a repeatable list-typed element (e.g. `xs:NMTOKENS`) is now read as the items of
  one list, not as several elements.
- The setting `normalizeText` was removed. XML to JSON normalizes whitespace by the `xs:whiteSpace` facet of each
  value's type instead, see [Data Types](#data-types): values of `xs:string` and mixed content are no longer collapsed,
  values of types like `xs:token` are also normalized in attributes.
- `SerializerStyle` has no `indexKey` anymore, so its canonical constructor takes six arguments with `orderKey`
  last. The six-argument constructor of 1.1 (with `indexKey` last) was removed: a 1.1 call still compiles, but its
  last argument is now used as the order key.
