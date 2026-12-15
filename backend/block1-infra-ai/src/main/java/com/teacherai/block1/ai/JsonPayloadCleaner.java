package com.teacherai.block1.ai;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 大模型结构化输出 JSON 清洗工具。
 *
 * <p>处理两类常见脏输出：</p>
 * <ol>
 *   <li>剥离 Markdown 代码块包裹（如 {@code ```json ... ```}）；</li>
 *   <li>通过括号深度 + JSON 字符串转义感知扫描，从前后夹杂说明文字的回复中精准截取首个完整 JSON 对象或数组，
 *       避免尾部解释文本中含有 {@code &#125;} 或 {@code ]} 时导致截断损坏。</li>
 * </ol>
 */
public final class JsonPayloadCleaner {

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile("```(?:json|JSON)?\\s*([\\s\\S]*?)```");

    private JsonPayloadCleaner() {
    }

    public static String cleanToJson(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        Matcher matcher = CODE_FENCE_PATTERN.matcher(trimmed);
        if (matcher.find()) {
            trimmed = matcher.group(1).trim();
        }
        int firstObj = trimmed.indexOf('{');
        int firstArr = trimmed.indexOf('[');
        int start = -1;
        char openChar = 0;
        char closeChar = 0;
        if (firstObj >= 0 && (firstArr < 0 || firstObj < firstArr)) {
            start = firstObj;
            openChar = '{';
            closeChar = '}';
        } else if (firstArr >= 0) {
            start = firstArr;
            openChar = '[';
            closeChar = ']';
        }
        if (start < 0) {
            return trimmed;
        }
        int balancedEnd = findBalancedEnd(trimmed, start, openChar, closeChar);
        if (balancedEnd > start) {
            return trimmed.substring(start, balancedEnd + 1).trim();
        }
        int fallbackEnd = trimmed.lastIndexOf(closeChar);
        if (fallbackEnd > start) {
            return trimmed.substring(start, fallbackEnd + 1).trim();
        }
        return trimmed.substring(start).trim();
    }

    private static int findBalancedEnd(String text, int start, char openChar, char closeChar) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (ch == '\\') {
                    escaped = true;
                } else if (ch == '"') {
                    inString = false;
                }
                continue;
            }
            if (ch == '"') {
                inString = true;
            } else if (ch == openChar) {
                depth++;
            } else if (ch == closeChar) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
