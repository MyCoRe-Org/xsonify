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

For details, refer to the [xsonify-serializer README](xsonify-serializer/README.md).

### 2. xsonify-xsd

This module loads XML Schema Definition (XSD) files with Apache Xerces-J, which it embeds, and gives access to the
declarations of the elements and attributes: their content models, attributes and simple types.

For details, refer to the [xsonify-xsd README](xsonify-xsd/README.md).

## LIMITATIONS, BUGS AND TODO

* mods uses different xlink namespace than mycore. Currently, the check is deactivated in xsonify, but shouldn't be
  because it can lead to unexpected behaviour.
* fix XmlEqualityChecker debug -> should break as soon as there is a conflict (breaks at root currently)
* remove fixed values of xsd -> optional
* see the [limitations of xsonify-xsd](xsonify-xsd/README.md#limitations)
