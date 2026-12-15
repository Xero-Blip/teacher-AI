package com.teacherai.block2.parser;

import java.util.ArrayList;
import java.util.List;

/** 文本归一化与格式化工具：统一空白清洗、标题截断、表格行拼接与音视频时间戳格式化。 */
public final class TextNormalizer {

    /** 与 kb_chunk.section_title / kb_material.file_name 列宽一致（VARCHAR(255)）。 */
    public static final int MAX_TITLE_LENGTH = 255;

    private TextNormalizer() {
    }

    /** 段落级归一化：统一换行、压缩多余空格与连续空行，保留段落结构。 */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n')
                .replace('\u00A0', ' ')
                .replace('\u3000', ' ')
                .replace("\t", " ");
        StringBuilder sb = new StringBuilder(text.length());
        int consecutiveBlank = 0;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip().replaceAll(" {2,}", " ");
            if (trimmed.isEmpty()) {
                if (++consecutiveBlank <= 1) {
                    sb.append('\n');
                }
            } else {
                consecutiveBlank = 0;
                sb.append(trimmed).append('\n');
            }
        }
        return sb.toString().strip();
    }

    /** 单行归一化：将所有空白压成单个空格。 */
    public static String singleLine(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00A0', ' ').replace('\u3000', ' ')
                .replaceAll("\\s+", " ")
                .strip();
    }

    /** 清洗并截断至指定长度，空白返回 null。 */
    public static String truncate(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        String text = singleLine(raw);
        if (text.isEmpty()) {
            return null;
        }
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    /** 将单行表格单元格清洗后以 " | " 拼接，空行返回空串。 */
    public static String joinTableRow(Iterable<String> rawCells) {
        List<String> cells = new ArrayList<>();
        for (String rawCell : rawCells) {
            String cellText = singleLine(rawCell);
            if (!cellText.isEmpty()) {
                cells.add(cellText);
            }
        }
        return String.join(" | ", cells);
    }

    /** 秒数格式化为 mm:ss 或 hh:mm:ss。 */
    public static String formatTimestamp(double seconds) {
        long total = Math.max(0L, Math.round(seconds));
        long minutes = total / 60;
        long secs = total % 60;
        long hours = minutes / 60;
        return hours > 0
                ? String.format("%02d:%02d:%02d", hours, minutes % 60, secs)
                : String.format("%02d:%02d", minutes, secs);
    }
}
