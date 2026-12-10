# xsonify-serializer

The xsonify Serializer Module provides functionality to convert between XML and JSON formats based on an XML Schema
Definition (XSD). It ensures that the serialization and deserialization processes adhere to the rules and structures
defined in the XSD, preserving data integrity and facilitating data interchange between systems.

## Table of Contents

- [Usage](#usage)
    - [XML to JSON Serialization](#xml-to-json-serialization)
    - [JSON to XML Serialization](#json-to-xml-serialization)
- [Configuration](#configuration)
    - [SerializerSettings](#serializersettings)
    - [SerializerStyle](#serializerstyle)
- [Data Types](#data-types)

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
the serializer. Use the same settings and style in both directions.

```java
SerializerStyle style = new SerializerStyle();
XmlName rootName = XmlName.of(xmlDocument.getRootElement());
Json2XmlSerializer.Options options = Json2XmlSerializer.Options.withRootName(rootName, List.of());
Json2XmlSerializer json2xmlSerializer = new Json2XmlSerializer(xsd, settings, style, options);

Document serializedXml = json2xmlSerializer.serialize(serializedJson);
System.out.println(new XMLOutputter(Format.getPrettyFormat()).outputString(serializedXml));
```

Use `Options.withRootLocalName("mods", namespaces)` to resolve the root namespace from the schema, or
`Options.inferRoot(namespaces)` when the JSON contains the root wrapper (`omitRootElement(false)`).
The namespace list is copied. A configured serializer can be shared across threads.

When migrating from the setter API, pass the former `setRootName` or `setRootLocalName` argument to the corresponding
option factory and pass the former `setNamespaces` or `addNamespace` values as the namespace list.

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
- **normalizeText**: (boolean) Normalize text content: each sequence of whitespace becomes a single space, leading and
  trailing whitespace is removed. In mixed content, whitespace next to an element is kept as a single space. Default is
  `true`.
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
    - `UTF_8_ENCODING`: Write the mixed content as an XML string (normalized if `normalizeText` is set). The string
      declares the namespaces it uses, including `xmlns=""` on elements without namespace, so it can be parsed on its
      own.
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

#### Example Usage

```java
SerializerSettings settings = new SerializerSettingsBuilder()
    .omitRootElement(false)
    .elementPrefixHandling(PrefixHandling.RETAIN_ORIGINAL)
    .namespaceHandling(NamespaceDeclaration.ADD)
    .plainTextHandling(PlainTextHandling.SIMPLIFY_IF_POSSIBLE)
    .jsonStructure(JsonStructure.SCHEMA_BASED)
    .attributePrefixHandling(PrefixHandling.OMIT_IF_NO_CONFLICT)
    .mixedContentHandling(MixedContentHandling.UTF_8_ENCODING)
    .build();
```

### SerializerStyle
SerializerStyle defines stylistic aspects of the JSON output, such as prefixes and keys used for attributes and text content.

#### Available Styles
- **attributePrefix:** Prefix for attributes (default is "@").
- **xmlnsPrefix:** Prefix for namespace declarations (default is "@xmlns").
- **textKey:** Key used for text content (default is "$").
- **mixedContentKey:** Key used for mixed content (default is "$content").
- **mixedContentElementNameKey:** Key for element names in mixed content (default is "$name").
- **indexKey:** Key for element positions, only read for json written by xsonify 1.1 (default is "$index").
- **orderKey:** Key for the names of the child elements in document order (default is "$order").
  Children are grouped by name in json. If the grouping changes their order, the parent gets this key, so the
  original order can be restored:
  `{"$order": ["topic", "geographic", "topic"], "topic": ["a", "c"], "geographic": ["b"]}`.
  When converting json to xml, names without a remaining element are skipped and elements missing in the
  order are appended.

```java
SerializerStyle style = new SerializerStyle(
    "@attr_", // attributePrefix
    "@ns_",   // xmlnsPrefix
    "_text",  // textKey
    "_content", // mixedContentKey
    "_element", // mixedContentElementNameKey
    "_idx",    // indexKey
    "_order"   // orderKey
);
```

## Data Types

XML to JSON writes the values of elements and attributes as JSON numbers or booleans if the schema declares a
numeric type (`xs:int`, `xs:decimal`, `xs:double`, ...) or `xs:boolean`; every other value is a JSON string.

JSON keeps the value, not its lexical form. JSON to XML therefore writes the canonical form, so a round trip can
change the text while the value stays the same for the schema:

- leading zeros and a plus sign are lost: `<part order="0052">` becomes `"@order": 52` and `order="52"`,
- `1` and `0` of `xs:boolean` become `true` and `false`.

Values without a JSON representation, like `INF`, `-INF` and `NaN` of `xs:double`, or values that don't match their
type, are kept as JSON strings.
