# xsonify

xsonify is a framework designed for converting between XML and JSON formats while preserving schema definitions.
It supports sophisticated serialization and deserialization mechanisms that adhere to XML Schema Definitions (XSD),
making it ideal for scenarios where data format interoperability is essential.

## Project Structure

xsonify is composed of several modules, each providing unique functionality to streamline the XML-JSON transformation
process. Here are the primary modules in the project:

### 1. xsonify-serializer

This module handles the core serialization and deserialization logic, offering flexible configuration to control the
transformation process. xsonify-serializer includes customizable settings for handling namespaces, prefixes, mixed
content, and other aspects of XML and JSON structures.
It also generates a JSON Schema of the JSON it writes for an XML schema (`JsonSchemaGenerator`).

For details, refer to the [xsonify-serializer README](xsonify-serializer/README.md).

### 2. xsonify-xsd

This module loads XML Schema Definition (XSD) files with Apache Xerces-J, which it embeds, and gives access to the
declarations of the elements and attributes: their content models, attributes and simple types.

For details, refer to the [xsonify-xsd README](xsonify-xsd/README.md).

### 3. xsonify-xml

XML documents are [JDOM2](http://www.jdom.org/) documents (`org.jdom2.Document`, `Element`, `Namespace`). This module
adds what xsonify needs on top of JDOM: names and paths (`XmlName`, `XmlExpandedName`, `XmlPath`), the content of an
element as xsonify sees it (`XmlContents`) and namespace helpers (`XmlNamespaces`).

xsonify only looks at elements and text: comments, processing instructions and entity references are ignored, and
adjacent text and CDATA nodes are one text. Whether text consisting only of whitespace is content or formatting depends
on the element: `XmlContents.getAllContent` keeps it, `getContent` ignores it between child elements. The serializer
decides by the schema type of the element.

Be aware that JDOM's `Namespace.equals` compares the URIs only. `XmlName` and `XmlNamespaces.same` compare the prefixes
too.

## LIMITATIONS, BUGS AND TODO

* text between the child elements of `xs:any` content loses its position, unless the `xs:any` is in mixed content, see
  the [xsonify-serializer README](xsonify-serializer/README.md#text-in-xsany-content).
* mods uses different xlink namespace than mycore. Currently, the check is deactivated in xsonify, but shouldn't be
  because it can lead to unexpected behaviour.
* remove fixed values of xsd -> optional
* see the [limitations of xsonify-xsd](xsonify-xsd/README.md#limitations)
