package com.teacherai.block2.parser;

/** 证据锚点统一格式化工具（P.页码 / Slide 页 / ¶段号 / Tbl.表号 / L.行号 / mm:ss）。 */
public final class SourceLocator {

    /** 无法确定位置时的兜底值（与整体英文短格式保持一致，实际极少触发）。 */
    public static final String UNKNOWN = "N/A";

    /** 时:分:秒（关键帧标签常见形式）。 */
    private static final java.util.regex.Pattern HOUR_FORMAT =
            java.util.regex.Pattern.compile("^\\d{1,2}:\\d{2}:\\d{2}$");

    /** 分:秒。 */
    private static final java.util.regex.Pattern MINUTE_FORMAT =
            java.util.regex.Pattern.compile("^\\d{1,2}:\\d{2}$");

    private SourceLocator() {
    }

    /** PDF：{@code P.12} */
    public static String page(int page) {
        return "P." + page;
    }

    /** PPTX：{@code Slide 5} */
    public static String slide(int slide) {
        return "Slide " + slide;
    }

    /** DOCX 段落：单段 {@code ¶18}，跨段 {@code ¶12-15} */
    public static String paragraph(int startParagraph, int endParagraph) {
        return (startParagraph == endParagraph)
                ? "¶" + startParagraph
                : "¶" + startParagraph + "-" + endParagraph;
    }

    /** DOCX 表格：{@code Tbl.2} */
    public static String table(int tableIndex) {
        return "Tbl." + tableIndex;
    }

    /** 文本 / 源码行号区间：单行 {@code L.5}，多行 {@code L.61-120} */
    public static String lines(int startLine, int endLine) {
        return (startLine == endLine)
                ? "L." + startLine
                : "L." + startLine + "-" + endLine;
    }

    /** 音视频时间段：起止相同则只显示一个时间点，如 {@code 03:20} */
    public static String timeRange(double startSec, double endSec) {
        String start = TextNormalizer.formatTimestamp(startSec);
        if (startSec >= endSec) {
            return start;
        }
        return start + "-" + TextNormalizer.formatTimestamp(endSec);
    }

    /**
     * 视频关键帧时间点，统一成与转写片段相同的 {@code mm:ss} / {@code hh:mm:ss} 形式。
     *
     * <p>多模态适配层返回的时间标签可能是 {@code 00:00:15}（时:分:秒）也可能是 {@code 03:20}
     * （分:秒），前端角标需要统一口径，所以这里做一次归一化：
     * 三段式按「时:分:秒」换算后重新格式化，两段式直接沿用。</p>
     */
    public static String keyframe(String timestampLabel) {
        if (timestampLabel == null || timestampLabel.isBlank()) {
            return UNKNOWN;
        }
        String label = timestampLabel.strip();
        if (HOUR_FORMAT.matcher(label).matches()) {
            String[] parts = label.split(":");
            double seconds = Integer.parseInt(parts[0]) * 3600.0
                    + Integer.parseInt(parts[1]) * 60.0
                    + Integer.parseInt(parts[2]);
            return TextNormalizer.formatTimestamp(seconds);
        }
        if (MINUTE_FORMAT.matcher(label).matches()) {
            return label;
        }
        return label;
    }

    /** 兜底：拿不到具体位置时统一返回 {@link #UNKNOWN}。 */
    public static String unknown() {
        return UNKNOWN;
    }
}
