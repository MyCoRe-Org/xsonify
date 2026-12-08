package org.mycore.xsonify.xml;

/**
 * Escapes text and attribute values for the XML output of {@link XmlElement} and {@link XmlText}.
 */
final class XmlEscape {

    private XmlEscape() {
    }

    /**
     * Escapes a text node: {@code &}, {@code <}, {@code >} in {@code ]]>}, and carriage returns, which a parser would
     * otherwise turn into line feeds. Any other {@code >} is kept as it is, as it was written before 1.2.1, so the
     * mixed content {@link XmlElement#encodeContent} puts into the JSON doesn't change.
     *
     * @param text the text
     * @return the escaped text
     */
    static String text(String text) {
        return escape(text, false);
    }

    /**
     * Escapes an attribute value written in double quotes: like {@link #text(String)}, plus {@code "} and tabs and
     * line feeds, which a parser would otherwise normalize to spaces.
     *
     * @param value the attribute value
     * @return the escaped value
     */
    static String attribute(String value) {
        return escape(value, true);
    }

    private static String escape(String value, boolean attribute) {
        StringBuilder sb = null;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            String replacement = switch (c) {
                case '&' -> "&amp;";
                case '<' -> "&lt;";
                // only "]]>" isn't allowed in text
                case '>' -> i >= 2 && value.charAt(i - 1) == ']' && value.charAt(i - 2) == ']' ? "&gt;" : null;
                case '\r' -> "&#13;";
                case '"' -> attribute ? "&quot;" : null;
                case '\t' -> attribute ? "&#9;" : null;
                case '\n' -> attribute ? "&#10;" : null;
                default -> null;
            };
            if (replacement != null && sb == null) {
                sb = new StringBuilder(value.length() + 16).append(value, 0, i);
            }
            if (sb != null) {
                if (replacement != null) {
                    sb.append(replacement);
                } else {
                    sb.append(c);
                }
            }
        }
        return sb != null ? sb.toString() : value;
    }

}
