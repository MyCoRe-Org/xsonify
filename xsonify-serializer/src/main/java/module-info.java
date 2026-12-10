module org.mycore.xsonify.serialize {
    requires transitive com.fasterxml.jackson.databind;
    requires transitive org.mycore.xsonify.xsd;

    exports org.mycore.xsonify.serialize;
}
