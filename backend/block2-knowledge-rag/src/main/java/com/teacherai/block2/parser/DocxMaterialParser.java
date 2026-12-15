package com.teacherai.block2.parser;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** DOCX 解析器（Apache POI）：按章节与段落聚合抽取正文与表格，锚点为 ¶段号 / Tbl.表号。 */
@Component
@ConditionalOnRealKnowledgeRag
public class DocxMaterialParser implements MaterialParser {

    private static final Set<String> EXTENSIONS = Set.of("docx");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^(?:heading|标题)\\s*([1-6])$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMERIC_STYLE_PATTERN = Pattern.compile("^([1-6])$");
    private static final int PARAGRAPH_PACK_TARGET_CHARS = 350;

    @Override
    public Set<String> supportedExtensions() {
        return EXTENSIONS;
    }

    @Override
    public ParsedDocument parse(Path file, String extension) {
        List<ParsedSegment> segments = new ArrayList<>();
        String docTitle = null;
        try (InputStream in = Files.newInputStream(file);
             XWPFDocument document = new XWPFDocument(in)) {
            String currentSection = null;
            int paragraphIndex = 0;
            int tableIndex = 0;

            // 段落累积缓冲
            StringBuilder buffer = new StringBuilder();
            int bufferStartParagraph = 0;
            int bufferEndParagraph = 0;
            String bufferSection = null;

            for (IBodyElement element : document.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    paragraphIndex++;
                    String text = TextNormalizer.normalize(paragraph.getText());
                    boolean heading = headingLevel(paragraph) > 0 && !text.isEmpty();
                    if (heading) {
                        // 进入新章节：先把上一章节的缓冲输出
                        if (flush(segments, buffer, bufferStartParagraph, bufferEndParagraph, bufferSection)) {
                            buffer = new StringBuilder();
                        }
                        currentSection = TextNormalizer.truncate(text, TextNormalizer.MAX_TITLE_LENGTH);
                        if (docTitle == null) {
                            docTitle = currentSection;
                        }
                    }
                    if (text.isEmpty()) {
                        continue;
                    }
                    if (buffer.isEmpty()) {
                        bufferStartParagraph = paragraphIndex;
                        bufferSection = currentSection;
                    }
                    buffer.append(text).append('\n');
                    bufferEndParagraph = paragraphIndex;
                    if (buffer.length() >= PARAGRAPH_PACK_TARGET_CHARS) {
                        if (flush(segments, buffer, bufferStartParagraph, bufferEndParagraph, bufferSection)) {
                            buffer = new StringBuilder();
                        }
                    }
                } else if (element instanceof XWPFTable table) {
                    if (flush(segments, buffer, bufferStartParagraph, bufferEndParagraph, bufferSection)) {
                        buffer = new StringBuilder();
                    }
                    tableIndex++;
                    String text = extractTableText(table);
                    if (!text.isEmpty()) {
                        segments.add(new ParsedSegment(text, SourceLocator.table(tableIndex), currentSection));
                    }
                }
            }
            flush(segments, buffer, bufferStartParagraph, bufferEndParagraph, bufferSection);
        } catch (Exception ex) {
            throw new MaterialParseException("DOCX 解析失败: " + ex.getMessage(), ex);
        }
        if (segments.isEmpty()) {
            throw new MaterialParseException("DOCX 未抽取到任何文字内容");
        }
        return new ParsedDocument(docTitle, "docx", segments);
    }

    /**
     * 输出累积缓冲为一个解析段落，返回是否真的输出了内容。
     */
    private boolean flush(List<ParsedSegment> segments, StringBuilder buffer,
                          int startParagraph, int endParagraph, String sectionTitle) {
        if (buffer.isEmpty()) {
            return false;
        }
        String text = TextNormalizer.normalize(buffer.toString());
        buffer.setLength(0);
        if (text.isEmpty()) {
            return false;
        }
        String locator = SourceLocator.paragraph(startParagraph, endParagraph);
        segments.add(new ParsedSegment(text, locator, sectionTitle));
        return true;
    }

    private int headingLevel(XWPFParagraph paragraph) {
        String style = paragraph.getStyle();
        if (style == null || style.isBlank()) {
            return 0;
        }
        String normalized = style.trim();
        Matcher matcher = HEADING_PATTERN.matcher(normalized);
        if (matcher.matches()) {
            return Integer.parseInt(matcher.group(1));
        }
        Matcher numeric = NUMERIC_STYLE_PATTERN.matcher(normalized);
        if (numeric.matches()) {
            return Integer.parseInt(numeric.group(1));
        }
        return 0;
    }

    private String extractTableText(XWPFTable table) {
        StringBuilder sb = new StringBuilder();
        for (XWPFTableRow row : table.getRows()) {
            String rowText = TextNormalizer.joinTableRow(
                    row.getTableCells().stream().map(XWPFTableCell::getText).toList());
            if (!rowText.isEmpty()) {
                sb.append(rowText).append('\n');
            }
        }
        return TextNormalizer.normalize(sb.toString());
    }
}
