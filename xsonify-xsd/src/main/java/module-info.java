/**
 * Provides classes for parsing and handling XML Schema Definition (XSD) files.
 * This module is part of the xsonify framework and aims to simplify the process
 * of XSD parsing, validation, and manipulation.
 *
 * <p>This module has dependencies on the following modules:</p>
 * <ul>
 *     <li>{@code java.xml} - Required for XML parsing and manipulation.</li>
 *     <li>{@code org.mycore.xsonify.xml} - XML names, paths, and JDOM2 types.</li>
 * </ul>
 *
 * <p><strong>Module Features:</strong></p>
 * <ul>
 *     <li>Loading XSD files with Xerces-J, including imports, includes and redefines.</li>
 *     <li>Checking the schema: errors in the schema are fatal.</li>
 *     <li>Querying the element and attribute declarations, their content models and simple types.</li>
 * </ul>
 */
module org.mycore.xsonify.xsd {
    requires transitive java.xml;
    requires transitive org.mycore.xsonify.xml;
    // Xerces (XML Schema component model) is only needed to compile: the jar contains it, relocated to the
    // non-exported package org.mycore.xsonify.xsd.internal.xerces (see pom.xml)
    requires static xercesImpl;

    exports org.mycore.xsonify.xsd;
}
