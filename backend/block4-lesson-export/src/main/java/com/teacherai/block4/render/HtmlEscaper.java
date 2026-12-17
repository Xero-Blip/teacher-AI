package com.teacherai.block4.render;

/**
 * The single escaping entry point for all user-controlled lesson content.
 * Escaping happens before any Markdown-to-HTML expansion, so raw HTML in
 * Markdown, titles, terms and quiz text can never become active markup.
 */
public final class HtmlEscaper {

    private HtmlEscaper() {
    }

    public static String escape(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * Escapes a value for a double-quoted attribute. Newlines are encoded so
     * multi-line tooltip content survives HTML attribute parsing.
     */
    public static String escapeAttribute(String value) {
        return escape(value).replace("\n", "&#10;");
    }
}
