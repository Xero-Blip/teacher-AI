package com.teacherai.block4.render;

import com.teacherai.contract.lesson.TermGlossDTO;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wraps glossary terms found in rendered HTML text nodes with native
 * {@code button.term} elements. Tags, code blocks and existing headings are never
 * touched; longest term wins at each position and HTML entities are skipped as
 * indivisible units so a term like "amp" can never split {@code &amp;}.
 */
public final class TermHighlighter {

    private static final Set<String> SKIP_TAGS = Set.of(
            "pre", "code", "a", "h1", "h2", "h3", "h4", "h5", "h6",
            "script", "style", "button", "textarea", "select", "option");
    private static final Pattern ENTITY = Pattern.compile("&(?:#\\d+|#x[0-9A-Fa-f]+|[A-Za-z][A-Za-z0-9]+);");

    public String highlight(String html, List<TermGlossDTO> terms) {
        if (html == null || html.isEmpty()) {
            return "";
        }
        if (terms == null || terms.isEmpty()) {
            return html;
        }

        Map<String, TermGlossDTO> byEscapedTerm = new LinkedHashMap<>();
        for (TermGlossDTO term : terms) {
            if (term == null || term.term() == null || term.term().isBlank()) {
                continue;
            }
            String escapedTerm = HtmlEscaper.escape(term.term().trim());
            if (!escapedTerm.isEmpty()) {
                byEscapedTerm.putIfAbsent(escapedTerm, term);
            }
        }
        if (byEscapedTerm.isEmpty()) {
            return html;
        }
        List<String> needles = new ArrayList<>(byEscapedTerm.keySet());
        needles.sort(Comparator.comparingInt(String::length).reversed());

        StringBuilder out = new StringBuilder(html.length() + 64);
        Deque<String> skipStack = new ArrayDeque<>();
        int i = 0;
        int n = html.length();
        while (i < n) {
            char c = html.charAt(i);
            if (c == '<') {
                int close = html.indexOf('>', i);
                if (close < 0) {
                    out.append(html, i, n);
                    break;
                }
                String tag = html.substring(i, close + 1);
                out.append(tag);
                updateSkipStack(tag, skipStack);
                i = close + 1;
                continue;
            }
            if (!skipStack.isEmpty()) {
                int nextTag = html.indexOf('<', i);
                if (nextTag < 0) {
                    out.append(html, i, n);
                    break;
                }
                out.append(html, i, nextTag);
                i = nextTag;
                continue;
            }
            int nextTag = html.indexOf('<', i);
            if (nextTag < 0) {
                nextTag = n;
            }
            out.append(replaceTerms(html.substring(i, nextTag), needles, byEscapedTerm));
            i = nextTag;
        }
        return out.toString();
    }

    private String replaceTerms(String text, List<String> needles, Map<String, TermGlossDTO> terms) {
        StringBuilder out = new StringBuilder(text.length() + 32);
        int i = 0;
        while (i < text.length()) {
            String matched = null;
            for (String needle : needles) {
                if (text.startsWith(needle, i)) {
                    matched = needle;
                    break;
                }
            }
            if (matched == null) {
                // Never start a term match inside an HTML entity: only a needle
                // beginning with '&' (an escaped term such as "a < b") may match
                // here, and such a needle is itself made of whole entities.
                if (text.charAt(i) == '&') {
                    Matcher entity = ENTITY.matcher(text);
                    entity.region(i, text.length());
                    if (entity.lookingAt()) {
                        out.append(text, i, entity.end());
                        i = entity.end();
                        continue;
                    }
                }
                out.append(text.charAt(i));
                i++;
                continue;
            }
            TermGlossDTO term = terms.get(matched);
            String definition = term.formalDef() == null || term.formalDef().isBlank()
                    ? "—" : term.formalDef();
            String plain = term.plainAnalogy() == null || term.plainAnalogy().isBlank()
                    ? "—" : term.plainAnalogy();
            out.append("<button type=\"button\" class=\"term\" aria-expanded=\"false\" data-definition=\"")
                    .append(HtmlEscaper.escapeAttribute(definition))
                    .append("\" data-plain=\"")
                    .append(HtmlEscaper.escapeAttribute(plain))
                    .append("\">")
                    .append(matched)
                    .append("</button>");
            i += matched.length();
        }
        return out.toString();
    }

    private static void updateSkipStack(String tag, Deque<String> stack) {
        if (tag.startsWith("<!--") || tag.startsWith("<!") || tag.startsWith("<?")) {
            return;
        }
        boolean closing = tag.startsWith("</");
        boolean selfClosing = tag.endsWith("/>");
        int from = closing ? 2 : 1;
        int to = tag.length() - (selfClosing ? 2 : 1);
        if (to <= from) {
            return;
        }
        String body = tag.substring(from, to).trim();
        int nameEnd = 0;
        while (nameEnd < body.length()
                && !Character.isWhitespace(body.charAt(nameEnd))
                && body.charAt(nameEnd) != '/') {
            nameEnd++;
        }
        String name = body.substring(0, nameEnd).toLowerCase(Locale.ROOT);
        if (!SKIP_TAGS.contains(name)) {
            return;
        }
        if (closing) {
            boolean present = false;
            for (String open : stack) {
                if (open.equals(name)) {
                    present = true;
                    break;
                }
            }
            if (!present) {
                return;
            }
            while (!stack.isEmpty()) {
                String top = stack.pop();
                if (top.equals(name)) {
                    break;
                }
            }
        } else if (!selfClosing) {
            stack.push(name);
        }
    }
}

