package com.teacherai.block4.render;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic, dependency-free Markdown subset renderer for lesson blocks.
 *
 * <p>Security order is non-negotiable: the full input is HTML-escaped first,
 * then Markdown constructs are expanded into semantic tags. Raw HTML can
 * therefore never pass through. Supported constructs: ATX headings, bold,
 * inline code, fenced code blocks, unordered/ordered lists, blockquotes,
 * horizontal rules and paragraphs. Single line breaks become {@code <br>} so
 * teaching text keeps its authored line structure without pre-wrap styling.</p>
 */
public final class MarkdownRenderer {

    private static final Pattern FENCE = Pattern.compile("^\\s*(```|~~~)\\s*([^\\s`]*).*$");
    private static final Pattern HEADING = Pattern.compile("^(#{1,6})\\s+(.*)$");
    private static final Pattern UNORDERED = Pattern.compile("^\\s*[-*+]\\s+(.*)$");
    private static final Pattern ORDERED = Pattern.compile("^\\s*\\d+[.)]\\s+(.*)$");
    private static final Pattern HORIZONTAL_RULE = Pattern.compile("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$");
    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");
    private static final Pattern SAFE_LANGUAGE = Pattern.compile("[^A-Za-z0-9_+.#-]");

    public String render(String markdown) {
        if (markdown == null || markdown.isEmpty()) {
            return "";
        }
        String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n');
        List<String> lines = Arrays.asList(normalized.split("\n", -1));
        StringBuilder out = new StringBuilder(normalized.length() * 2);
        int i = 0;
        while (i < lines.size()) {
            String line = lines.get(i);

            Matcher fence = FENCE.matcher(line);
            if (fence.matches()) {
                String marker = fence.group(1);
                String language = fence.group(2);
                i++;
                List<String> codeLines = new ArrayList<>();
                while (i < lines.size() && !lines.get(i).trim().startsWith(marker)) {
                    codeLines.add(lines.get(i));
                    i++;
                }
                if (i < lines.size()) {
                    i++; // closing fence
                }
                out.append("<pre><code");
                if (!language.isBlank()) {
                    String safeLanguage = SAFE_LANGUAGE.matcher(language).replaceAll("");
                    if (!safeLanguage.isEmpty()) {
                        out.append(" class=\"language-").append(safeLanguage).append("\"");
                    }
                }
                out.append('>')
                        .append(HtmlEscaper.escape(String.join("\n", codeLines)))
                        .append("</code></pre>\n");
                continue;
            }

            if (line.isBlank()) {
                i++;
                continue;
            }

            Matcher heading = HEADING.matcher(line);
            if (heading.matches()) {
                int markdownLevel = heading.group(1).length();
                // Lesson page already owns h1; Markdown headings start at h3.
                int htmlLevel = Math.min(6, Math.max(3, markdownLevel + 2));
                out.append("<h").append(htmlLevel).append('>')
                        .append(parseInline(heading.group(2).trim()))
                        .append("</h").append(htmlLevel).append(">\n");
                i++;
                continue;
            }

            if (HORIZONTAL_RULE.matcher(line).matches()) {
                out.append("<hr>\n");
                i++;
                continue;
            }

            if (line.trim().startsWith(">")) {
                List<String> quoted = new ArrayList<>();
                while (i < lines.size() && lines.get(i).trim().startsWith(">")) {
                    String content = lines.get(i).trim().substring(1);
                    if (content.startsWith(" ")) {
                        content = content.substring(1);
                    }
                    quoted.add(content);
                    i++;
                }
                out.append("<blockquote>\n")
                        .append(render(String.join("\n", quoted)))
                        .append("</blockquote>\n");
                continue;
            }

            if (UNORDERED.matcher(line).matches()) {
                out.append("<ul>\n");
                while (i < lines.size()) {
                    Matcher item = UNORDERED.matcher(lines.get(i));
                    if (!item.matches()) {
                        break;
                    }
                    out.append("<li>").append(parseInline(item.group(1).trim())).append("</li>\n");
                    i++;
                }
                out.append("</ul>\n");
                continue;
            }

            if (ORDERED.matcher(line).matches()) {
                out.append("<ol>\n");
                while (i < lines.size()) {
                    Matcher item = ORDERED.matcher(lines.get(i));
                    if (!item.matches()) {
                        break;
                    }
                    out.append("<li>").append(parseInline(item.group(1).trim())).append("</li>\n");
                    i++;
                }
                out.append("</ol>\n");
                continue;
            }

            // Paragraph: collect until a blank line or another block construct.
            List<String> paragraph = new ArrayList<>();
            while (i < lines.size()) {
                String current = lines.get(i);
                if (current.isBlank()
                        || FENCE.matcher(current).matches()
                        || HEADING.matcher(current).matches()
                        || HORIZONTAL_RULE.matcher(current).matches()
                        || current.trim().startsWith(">")
                        || UNORDERED.matcher(current).matches()
                        || ORDERED.matcher(current).matches()) {
                    break;
                }
                paragraph.add(current);
                i++;
            }
            if (!paragraph.isEmpty()) {
                out.append("<p>");
                for (int p = 0; p < paragraph.size(); p++) {
                    if (p > 0) {
                        out.append("<br>");
                    }
                    out.append(parseInline(paragraph.get(p)));
                }
                out.append("</p>\n");
            } else {
                // Defensive progress guarantee: never loop forever on an
                // unexpected construct.
                i++;
            }
        }
        return out.toString();
    }

    /**
     * Escapes raw text first, then expands inline code and bold. Code spans are
     * split out before emphasis so their content is never treated as Markdown.
     */
    private String parseInline(String raw) {
        String escaped = HtmlEscaper.escape(raw == null ? "" : raw);
        StringBuilder out = new StringBuilder(escaped.length() + 16);
        int index = 0;
        while (index < escaped.length()) {
            int open = escaped.indexOf('`', index);
            if (open < 0) {
                out.append(applyBold(escaped.substring(index)));
                break;
            }
            int close = escaped.indexOf('`', open + 1);
            if (close < 0) {
                out.append(applyBold(escaped.substring(index)));
                break;
            }
            out.append(applyBold(escaped.substring(index, open)));
            String code = escaped.substring(open + 1, close);
            if (code.isEmpty()) {
                out.append("``");
            } else {
                out.append("<code>").append(code).append("</code>");
            }
            index = close + 1;
        }
        return out.toString();
    }

    private static String applyBold(String text) {
        if (text.indexOf('*') < 0) {
            return text;
        }
        return BOLD.matcher(text).replaceAll("<strong>$1</strong>");
    }
}
