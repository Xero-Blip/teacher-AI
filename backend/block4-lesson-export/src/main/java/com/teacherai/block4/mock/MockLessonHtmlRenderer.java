package com.teacherai.block4.mock;

import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonSnapshotDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 区块 4 Mock HTML 预览渲染器（独立承担快照到独立 HTML 页面的转义与拼装）。
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block4-lesson", havingValue = "true", matchIfMissing = true)
public class MockLessonHtmlRenderer {

    public String render(LessonSnapshotDTO snapshot) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang='zh-CN'><head><meta charset='UTF-8'>")
                .append("<title>").append(escapeHtml(snapshot.title())).append("</title>")
                .append("<style>body{font-family:system-ui,-apple-system,sans-serif;max-width:860px;margin:24px auto;padding:0 16px;color:#1f2937;line-height:1.7;}")
                .append("header{border-bottom:2px solid #409eff;padding-bottom:12px;margin-bottom:20px;}")
                .append(".meta{font-size:13px;color:#6b7280;}")
                .append(".block{border:1px solid #e5e7eb;border-radius:8px;padding:16px;margin-bottom:16px;background:#fff;}")
                .append(".tag{display:inline-block;padding:2px 8px;border-radius:4px;font-size:12px;background:#ecf5ff;color:#409eff;margin-right:8px;}")
                .append("pre{background:#111827;color:#f3f4f6;padding:12px;border-radius:6px;overflow-x:auto;}")
                .append(".cite{font-size:12px;color:#059669;margin-top:8px;}</style></head><body>");
        sb.append("<header><h1>").append(escapeHtml(snapshot.title())).append("</h1>")
                .append("<div class='meta'>版本：v").append(snapshot.versionNo())
                .append(" ｜ 版本号 ID：").append(escapeHtml(snapshot.versionId()))
                .append(" ｜ 提交备注：").append(escapeHtml(snapshot.commitNote())).append("</div></header>");

        if (snapshot.learningObjectives() != null && !snapshot.learningObjectives().isEmpty()) {
            sb.append("<section class='block'><h3>教学目标</h3><ul>");
            for (String obj : snapshot.learningObjectives()) {
                sb.append("<li>").append(escapeHtml(obj)).append("</li>");
            }
            sb.append("</ul></section>");
        }

        for (LessonBlockDTO block : snapshot.blocks()) {
            sb.append("<section class='block'>")
                    .append("<div><span class='tag'>").append(block.blockType()).append("</span>")
                    .append("<code>").append(escapeHtml(block.blockId())).append("</code></div>")
                    .append("<h2>").append(escapeHtml(block.title())).append("</h2>")
                    .append("<p style='white-space:pre-wrap'>").append(escapeHtml(block.markdownContent())).append("</p>");
            if (block.codePayload() != null && block.codePayload().sourceCode() != null) {
                sb.append("<pre><code>").append(escapeHtml(block.codePayload().sourceCode())).append("</code></pre>");
            }
            if (block.citedChunkIds() != null && !block.citedChunkIds().isEmpty()) {
                sb.append("<div class='cite'>证据引用：").append(escapeHtml(String.join(", ", block.citedChunkIds()))).append("</div>");
            }
            sb.append("</section>");
        }
        sb.append("</body></html>");
        return sb.toString();
    }

    private String escapeHtml(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
