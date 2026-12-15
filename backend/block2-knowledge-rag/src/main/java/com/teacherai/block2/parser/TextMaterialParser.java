package com.teacherai.block2.parser;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import org.springframework.stereotype.Component;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 纯文本 / Markdown / 源码解析器：按 60 行分段并保留 L.起-止 锚点，UTF-8 解码失败自动回退 GB18030。 */
@Component
@ConditionalOnRealKnowledgeRag
public class TextMaterialParser implements MaterialParser {

    /** 单个解析段落覆盖的行数。 */
    private static final int LINES_PER_SEGMENT = 60;

    private static final Set<String> EXTENSIONS = Set.of(
            "txt", "md", "markdown", "csv", "log", "tex",
            "java", "py", "js", "ts", "vue", "c", "cpp", "h", "hpp", "cs", "go", "rs", "kt",
            "sql", "json", "xml", "yml", "yaml", "html", "css", "sh"
    );

    @Override
    public Set<String> supportedExtensions() {
        return EXTENSIONS;
    }

    @Override
    public ParsedDocument parse(Path file, String extension) {
        String raw;
        try {
            raw = decode(Files.readAllBytes(file));
        } catch (Exception ex) {
            throw new MaterialParseException("文本资料读取失败: " + ex.getMessage(), ex);
        }
        String normalized = TextNormalizer.normalize(raw);
        if (normalized.isEmpty()) {
            throw new MaterialParseException("文本资料内容为空");
        }
        String[] lines = normalized.split("\n", -1);
        List<ParsedSegment> segments = new ArrayList<>();
        for (int start = 0; start < lines.length; start += LINES_PER_SEGMENT) {
            int end = Math.min(lines.length, start + LINES_PER_SEGMENT);
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < end; i++) {
                if (!lines[i].isBlank()) {
                    sb.append(lines[i]).append('\n');
                }
            }
            String block = TextNormalizer.normalize(sb.toString());
            if (block.isEmpty()) {
                continue;
            }
            String locator = SourceLocator.lines(start + 1, end);
            segments.add(new ParsedSegment(block, locator, null));
        }
        if (segments.isEmpty()) {
            throw new MaterialParseException("文本资料中没有有效正文");
        }
        String title = TextNormalizer.truncate(segments.get(0).text(), 120);
        return new ParsedDocument(title, extension, segments);
    }

    private String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException ex) {
            return new String(bytes, Charset.forName("GB18030"));
        }
    }
}
