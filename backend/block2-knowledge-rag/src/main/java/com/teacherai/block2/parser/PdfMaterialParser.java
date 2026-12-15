package com.teacherai.block2.parser;

import com.teacherai.block2.config.ConditionalOnRealKnowledgeRag;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** PDF 解析器（Apache PDFBox 3.x）：逐页抽取正文并保留 P.{页码} 证据锚点，单页异常自动跳过。 */
@Component
@ConditionalOnRealKnowledgeRag
public class PdfMaterialParser implements MaterialParser {

    private static final Logger log = LoggerFactory.getLogger(PdfMaterialParser.class);

    private static final Set<String> EXTENSIONS = Set.of("pdf");

    @Override
    public Set<String> supportedExtensions() {
        return EXTENSIONS;
    }

    @Override
    public ParsedDocument parse(Path file, String extension) {
        List<ParsedSegment> segments = new ArrayList<>();
        String title = null;
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            if (document.isEncrypted()) {
                throw new MaterialParseException("PDF 已加密，无法解析正文");
            }
            PDDocumentInformation info = document.getDocumentInformation();
            if (info != null) {
                title = TextNormalizer.truncate(info.getTitle(), TextNormalizer.MAX_TITLE_LENGTH);
            }
            int pageCount = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            // PDFBox 页码从 1 开始；锚点统一格式化为 "P.{页码}"，由 SourceLocator 集中管理
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String raw;
                try {
                    raw = stripper.getText(document);
                } catch (Exception pageError) {
                    // 单页失败不影响整篇：记录告警后跳过该页（解析容错要求）
                    log.warn("PDF 第 {} 页抽取失败，已跳过: {}", page, pageError.getMessage());
                    continue;
                }
                String text = TextNormalizer.normalize(raw);
                if (!text.isEmpty()) {
                    segments.add(new ParsedSegment(text, SourceLocator.page(page), null));
                }
            }
        } catch (MaterialParseException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new MaterialParseException("PDF 解析失败: " + ex.getMessage(), ex);
        }
        if (segments.isEmpty()) {
            throw new MaterialParseException("PDF 未抽取到任何文字（可能是纯图片扫描件，请先用 OCR 处理）");
        }
        return new ParsedDocument(title, "pdf", segments);
    }
}
