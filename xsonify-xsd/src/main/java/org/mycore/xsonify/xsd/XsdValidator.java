package org.mycore.xsonify.xsd;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import javax.xml.validation.Schema;
import javax.xml.validation.ValidatorHandler;

import org.apache.xerces.impl.XMLErrorReporter;
import org.apache.xerces.impl.xs.SchemaGrammar;
import org.apache.xerces.jaxp.validation.XMLSchemaFactory;
import org.apache.xerces.util.MessageFormatter;
import org.apache.xerces.util.XMLGrammarPoolImpl;
import org.apache.xerces.xni.grammars.Grammar;
import org.apache.xerces.xni.grammars.XMLGrammarDescription;
import org.apache.xerces.xs.XSNamespaceItemList;
import org.jdom2.Attribute;
import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.Text;
import org.mycore.xsonify.xsd.XsdValidationError.Target;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.AttributesImpl;

/**
 * Validates JDOM documents against an {@link Xsd} with Xerces, and finds the node each error belongs to: the element,
 * its text or one of its attributes. A JSON client can then show the error at the field the node came from (see
 * {@code Json2XmlSerializer.serializeWithSources} of xsonify-serializer).
 * <p>
 * The validator uses the schema the {@link Xsd} was loaded from, without loading it again: {@code xsi:schemaLocation}
 * in a document is ignored, nothing is loaded while validating.
 * </p>
 * <p>
 * An invalid value gives one error, with the reason: the failed facet or datatype (e.g. {@code cvc-pattern-valid} with
 * the pattern), a duplicate ID, an undeclared prefix or an undeclared entity. Xerces follows it with a second error
 * which names the attribute or element but not the reason ({@code cvc-attribute.3}, {@code cvc-elt.4.1} of
 * {@code xsi:type}, and for a text {@code cvc-type.3.1.3} or {@code cvc-complex-type.2.2}); it is left out. Its
 * arguments can have more than those of the remaining error: the whole value, where the reason has only the invalid
 * item of a list, and the declared type, where the reason names the built-in type it failed (e.g. {@code integer} for
 * an {@code xs:int}). A client finds the value at the node of the error, and the declared type in the {@link Xsd}.
 * Such an error is only reported if no error of the value precedes it. Warnings aren't reported.
 * </p>
 * <p>
 * An {@code xs:IDREF} without its {@code xs:ID} ({@code cvc-id.1}) belongs to the root element: Xerces checks the
 * references at the end of the document, and doesn't tell where they are. Missing children belong to their parent.
 * </p>
 * <p>
 * Instances can be shared between threads.
 * </p>
 */
public final class XsdValidator {

    private static final String USE_GRAMMAR_POOL_ONLY
        = "http://apache.org/xml/features/internal/validation/schema/use-grammar-pool-only";

    private static final String ERROR_REPORTER = "http://apache.org/xml/properties/internal/error-reporter";

    // the domain of the messages of XML Schema in Xerces (XSMessageFormatter.SCHEMA_DOMAIN)
    private static final String SCHEMA_DOMAIN = "http://www.w3.org/TR/xml-schema-1";

    // the errors which name the attribute as their second argument (cvc-complex-type.4: a missing one)
    private static final Set<String> ATTRIBUTE_CODES = Set.of("cvc-attribute.3", "cvc-attribute.4",
        "cvc-complex-type.3.1", "cvc-complex-type.3.2.1", "cvc-complex-type.3.2.2", "cvc-complex-type.4",
        "cvc-type.3.1.1");

    // the errors of xsi:type and xsi:nil, by the local name of the attribute; they name it in another form, or not
    private static final Map<String, String> XSI_CODES = Map.of("cvc-elt.4.1", "type", "cvc-elt.4.2", "type",
        "cvc-elt.4.3", "type", "cvc-elt.3.1", "nil", "cvc-elt.3.2.1", "nil", "cvc-elt.3.2.2", "nil");

    // the errors of a value which don't name what has the value: a facet, the datatype, a duplicate ID, an undeclared
    // prefix of a QName, or an undeclared entity of an xs:ENTITY; the value is their first argument
    private static final Pattern VALUE_CODE = Pattern.compile("cvc-(datatype-valid\\..*|(pattern|enumeration"
        + "|length|minLength|maxLength|minInclusive|maxInclusive|minExclusive|maxExclusive|totalDigits"
        + "|fractionDigits)-valid|id\\.2)|Undeclared(Prefix|Entity)");

    // the errors of the text of an element, besides VALUE_CODE: the text is invalid (cvc-complex-type.2.2: of simple
    // content), not the fixed value, or not allowed in element-only content
    private static final Set<String> TEXT_CODES = Set.of("cvc-type.3.1.3", "cvc-complex-type.2.2",
        "cvc-elt.5.2.2.1", "cvc-elt.5.2.2.2.1", "cvc-elt.5.2.2.2.2", "cvc-complex-type.2.3");

    // the errors which follow an error of an attribute value: they name the attribute, but not the reason
    private static final Set<String> ATTRIBUTE_FOLLOW_UP_CODES = Set.of("cvc-attribute.3", "cvc-elt.4.1");

    // the errors which follow an error of the text: they name the element, but not the reason
    private static final Set<String> TEXT_FOLLOW_UP_CODES = Set.of("cvc-type.3.1.3", "cvc-complex-type.2.2");

    // content where the type allows none: of the text if the element has no children, else of the element
    private static final String EMPTY_CONTENT_CODE = "cvc-complex-type.2.1";

    private static final Namespace XSI_NAMESPACE
        = Namespace.getNamespace("xsi", "http://www.w3.org/2001/XMLSchema-instance");

    private final Schema schema;

    /**
     * @param xsd the schema
     */
    public XsdValidator(Xsd xsd) {
        List<Grammar> grammars = new ArrayList<>();
        XSNamespaceItemList namespaceItems = xsd.model().getNamespaceItems();
        for (int i = 0; i < namespaceItems.getLength(); i++) {
            // the grammar of XML Schema itself is built into Xerces
            if (namespaceItems.item(i) instanceof SchemaGrammar grammar
                && !XsdSimpleTypeDefinition.XML_SCHEMA_NAMESPACE.equals(grammar.getTargetNamespace())) {
                grammars.add(grammar);
            }
        }
        XMLGrammarPoolImpl pool = new XMLGrammarPoolImpl();
        pool.cacheGrammars(XMLGrammarDescription.XML_SCHEMA, grammars.toArray(new Grammar[0]));
        pool.lockPool();
        XMLSchemaFactory factory = new XMLSchemaFactory();
        try {
            factory.setFeature(USE_GRAMMAR_POOL_ONLY, true);
            this.schema = factory.newSchema(pool);
        } catch (SAXException exception) {
            throw new IllegalStateException("Unable to create the schema for validation", exception);
        }
    }

    /**
     * Validates a document.
     *
     * @param document the document
     * @return the errors in document order, empty if the document is valid
     */
    public List<XsdValidationError> validate(Document document) {
        return new Validation().validate(document);
    }

    /**
     * One validation: feeds the document to a validator handler of Xerces and keeps track of the current element.
     */
    private final class Validation implements ErrorHandler {

        private final ValidatorHandler handler = schema.newValidatorHandler();

        private final List<XsdValidationError> errors = new ArrayList<>();

        // the errors Xerces reported while it was given the current event
        private final List<RawError> reported = new ArrayList<>();

        // the code and arguments of the last message Xerces formatted
        private String lastCode;

        private Object[] lastArguments;

        Validation() {
            handler.setErrorHandler(this);
            captureCodes();
        }

        /**
         * Wraps the message formatter of Xerces to get the code and arguments of each error, which the
         * {@link SAXParseException} doesn't have. The messages are in English.
         */
        private void captureCodes() {
            try {
                if (handler.getProperty(ERROR_REPORTER) instanceof XMLErrorReporter reporter) {
                    MessageFormatter formatter = reporter.getMessageFormatter(SCHEMA_DOMAIN);
                    reporter.putMessageFormatter(SCHEMA_DOMAIN, (locale, key, arguments) -> {
                        lastCode = key;
                        lastArguments = arguments;
                        return formatter.formatMessage(Locale.ENGLISH, key, arguments);
                    });
                }
            } catch (SAXException unsupported) {
                // the code is taken from the message
            }
        }

        List<XsdValidationError> validate(Document document) {
            try {
                handler.startDocument();
                element(document.getRootElement());
                handler.endDocument();
                reported.forEach(error -> add(error, document.getRootElement(), null, Target.ELEMENT));
            } catch (SAXException exception) {
                // the error handler doesn't throw
                throw new IllegalStateException("Unable to validate", exception);
            }
            return List.copyOf(errors);
        }

        private void element(Element element) throws SAXException {
            List<Namespace> introduced = element.getNamespacesIntroduced().stream()
                .filter(namespace -> !Namespace.XML_NAMESPACE.getPrefix().equals(namespace.getPrefix()))
                .toList();
            for (Namespace namespace : introduced) {
                handler.startPrefixMapping(namespace.getPrefix(), namespace.getURI());
            }
            AttributesImpl attributes = new AttributesImpl();
            for (Attribute attribute : element.getAttributes()) {
                attributes.addAttribute(attribute.getNamespaceURI(), attribute.getName(),
                    attribute.getQualifiedName(), "CDATA", attribute.getValue());
            }
            handler.startElement(element.getNamespaceURI(), element.getName(), element.getQualifiedName(),
                attributes);
            startErrors(element);
            for (Content content : element.getContent()) {
                if (content instanceof Element child) {
                    element(child);
                } else if (content instanceof Text text) {
                    char[] chars = text.getText().toCharArray();
                    handler.characters(chars, 0, chars.length);
                    reported.forEach(error -> add(error, element, null, Target.TEXT));
                    reported.clear();
                }
            }
            handler.endElement(element.getNamespaceURI(), element.getName(), element.getQualifiedName());
            boolean afterValue = false;
            for (RawError error : reported) {
                boolean value = VALUE_CODE.matcher(error.code()).matches();
                if (afterValue && TEXT_FOLLOW_UP_CODES.contains(error.code())) {
                    // the error of the text value precedes it
                    afterValue = false;
                    continue;
                }
                afterValue = value;
                Attribute xsiAttribute = XSI_CODES.containsKey(error.code()) ? xsiAttribute(element, error) : null;
                boolean text = TEXT_CODES.contains(error.code()) || value
                    || EMPTY_CONTENT_CODE.equals(error.code()) && element.getChildren().isEmpty();
                add(error, element, xsiAttribute,
                    xsiAttribute != null ? Target.ATTRIBUTE : text ? Target.TEXT : Target.ELEMENT);
            }
            reported.clear();
            for (Namespace namespace : introduced) {
                handler.endPrefixMapping(namespace.getPrefix());
            }
        }

        /**
         * The errors of the start of an element: of its attributes, or of the element, e.g. it isn't allowed there or
         * misses a required attribute. An error of a value belongs to the attribute the next error names: Xerces
         * checks xsi:type first ({@code cvc-elt.4.1} follows an invalid value), then each attribute
         * ({@code cvc-attribute.3}). That error is left out if the error of the value is the attribute's. Xerces
         * checks an invalid xsi:type twice, the same error is reported once.
         */
        private void startErrors(Element element) {
            List<RawError> values = new ArrayList<>();
            Set<XsdValidationError> added = new HashSet<>();
            for (RawError error : reported) {
                if (VALUE_CODE.matcher(error.code()).matches()) {
                    values.add(error);
                    continue;
                }
                Attribute attribute = null;
                if (ATTRIBUTE_CODES.contains(error.code()) && error.arguments().size() > 1) {
                    attribute = attribute(element, error.arguments().get(1));
                } else if (XSI_CODES.containsKey(error.code())) {
                    attribute = xsiAttribute(element, error);
                }
                boolean valueOfAttribute = false;
                for (RawError value : values) {
                    // the value of the attribute; else of another one, which Xerces reports without a name
                    boolean named = ATTRIBUTE_CODES.contains(error.code()) || hasValue(attribute, value);
                    addOnce(added, value, element, named ? attribute : null,
                        named && attribute != null ? Target.ATTRIBUTE : Target.ELEMENT);
                    valueOfAttribute = named && attribute != null;
                }
                values.clear();
                if (!(valueOfAttribute && ATTRIBUTE_FOLLOW_UP_CODES.contains(error.code()))) {
                    addOnce(added, error, element, attribute, attribute != null ? Target.ATTRIBUTE : Target.ELEMENT);
                }
            }
            values.forEach(value -> addOnce(added, value, element, null, Target.ELEMENT));
            reported.clear();
        }

        private void addOnce(Set<XsdValidationError> added, RawError error, Element element, Attribute attribute,
            Target target) {
            XsdValidationError validationError = new XsdValidationError(error.code(), error.arguments(),
                error.message(), element, attribute, target);
            if (added.add(validationError)) {
                errors.add(validationError);
            }
        }

        private static boolean hasValue(Attribute attribute, RawError valueError) {
            return attribute != null && !valueError.arguments().isEmpty()
                && attribute.getValue().trim().equals(valueError.arguments().getFirst().trim());
        }

        private static Attribute xsiAttribute(Element element, RawError error) {
            return element.getAttribute(XSI_CODES.get(error.code()), XSI_NAMESPACE);
        }

        private static Attribute attribute(Element element, String qualifiedName) {
            return element.getAttributes().stream()
                .filter(attribute -> attribute.getQualifiedName().equals(qualifiedName))
                .findFirst().orElse(null);
        }

        private void add(RawError error, Element element, Attribute attribute, Target target) {
            errors.add(new XsdValidationError(error.code(), error.arguments(), error.message(), element, attribute,
                target));
        }

        private void report(SAXParseException exception) {
            String message = Objects.requireNonNullElse(exception.getMessage(), "");
            String code = lastCode;
            List<String> arguments = lastArguments == null ? List.of()
                : Arrays.stream(lastArguments).map(argument -> Objects.toString(argument, "")).toList();
            if (code == null) {
                int colon = message.indexOf(':');
                code = colon > 0 ? message.substring(0, colon) : "";
            }
            reported.add(new RawError(code, arguments, message));
            lastCode = null;
            lastArguments = null;
        }

        @Override
        public void warning(SAXParseException exception) {
            lastCode = null;
            lastArguments = null;
        }

        @Override
        public void error(SAXParseException exception) {
            report(exception);
        }

        @Override
        public void fatalError(SAXParseException exception) {
            report(exception);
        }

    }

    private record RawError(String code, List<String> arguments, String message) {
    }

}
