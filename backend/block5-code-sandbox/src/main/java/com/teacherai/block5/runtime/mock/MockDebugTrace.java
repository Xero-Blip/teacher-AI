package com.teacherai.block5.runtime.mock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fixed teaching traces. Source matching only selects a trace and never runs code.
 *
 * <p>内置两条教学轨迹（单链表逐结点累加 / 数组求和），并对其余任意 customCode
 * 提供逐行的通用模拟：按赋值语句推演局部变量、按 print 语句生成标准输出，
 * 仅用于零依赖的课堂演示，不执行任何真实代码。</p>
 *
 * <p>通用模拟具备最小的词法屏蔽与表达式求值能力：</p>
 * <ul>
 *   <li>注释与字符串字面量（含跨行三引号）在扫描前被屏蔽，字面量里的
 *       {@code while True} / {@code 1/0} 不会被误判为死循环或运行错误；</li>
 *   <li>赋值与 print 的右侧表达式支持变量引用、整数/浮点/字符串字面量、
 *       容器字面量、字符串拼接与 {@code + - * / %} 四则运算，单变量对照可看到真实数值差异。</li>
 * </ul>
 */
record MockDebugTrace(List<Frame> frames, Map<String, String> finalLocals, String finalOutput) {

    private static final int MAX_VALUE_LEN = 200;
    /** 简单赋值：name = expr（排除 ==；复合赋值由 COMPOUND_ASSIGN 单独处理）。 */
    private static final Pattern ASSIGN = Pattern.compile("^([A-Za-z_]\\w*)\\s*=(?!=)(.+)$");
    /** 复合赋值：name += / -= / *= expr。 */
    private static final Pattern COMPOUND_ASSIGN = Pattern.compile("^([A-Za-z_]\\w*)\\s*([+\\-*])=\\s*(.+)$");
    /** 简单 print：print(expr)。 */
    private static final Pattern PRINT = Pattern.compile("^print\\((.+)\\)$");
    /** 仅由标识符构成的表达式，用于判定是否为纯变量引用。 */
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_]\\w*$");

    private static final String LINKED_LIST = """
            class Node:
                def __init__(self, val, nxt=None):
                    self.val = val
                    self.next = nxt

            head = Node(10, Node(20, Node(30)))
            curr = head
            total = 0
            while curr is not None:
                total += curr.val
                print("visit:", curr.val, "total:", total)
                curr = curr.next
            print("done, sum =", total)
            """.stripTrailing();
    private static final String ARRAY = """
            nums = [10, 20, 30, 40]
            total = 0
            for i, val in enumerate(nums):
                total = total + val
                print(f"step {i}: val={val}, total={total}")
            print("final total =", total)
            """.stripTrailing();

    record Frame(int line, Map<String, String> locals, String outputBefore) {
        Frame(int line, Map<String, String> locals) {
            this(line, locals, "");
        }
    }

    static MockDebugTrace forSource(String language, String source) {
        if ("python".equalsIgnoreCase(language)) {
            String normalized = source == null ? "" : source.replace("\r\n", "\n").stripTrailing();
            if (!normalized.isEmpty()) {
                if (LINKED_LIST.equals(normalized)) {
                    return linkedList(true);
                }
                if (LINKED_LIST.replace("total += curr.val", "total = curr.val").equals(normalized)) {
                    return linkedList(false);
                }
                if (ARRAY.equals(normalized)) {
                    return array();
                }
            }
        }
        return generic(source);
    }

    /**
     * 通用逐行模拟：为任意 customCode（含单变量对照变体）提供稳定的暂停点、逐步变化的
     * 局部变量与标准输出增量，保证没有 codeBlockId 时代码仍可单步演示。
     */
    private static MockDebugTrace generic(String source) {
        String normalized = source == null ? "" : source.replace("\r\n", "\n");
        List<String> rawLines = Arrays.asList(normalized.split("\\R", -1));
        List<String> maskedLines = Arrays.asList(maskSource(normalized).split("\\R", -1));
        List<Frame> frames = new ArrayList<>();
        Map<String, String> vars = new LinkedHashMap<>();
        StringBuilder pending = new StringBuilder();
        for (int index = 0; index < rawLines.size(); index++) {
            String raw = rawLines.get(index);
            // 结构判定用屏蔽字面量的副本；取值与输出回到原文（两者长度与下标严格对齐）
            String masked = maskedLines.get(index);
            if (masked.isBlank()) {
                continue;
            }
            // 暂停点快照：当前行执行前的可见局部变量与已产生的输出
            frames.add(new Frame(index + 1, new LinkedHashMap<>(vars), pending.toString()));
            pending.setLength(0);

            int lead = masked.length() - masked.stripLeading().length();
            String trimmedMasked = masked.strip();
            Matcher compound = COMPOUND_ASSIGN.matcher(trimmedMasked);
            if (compound.matches()) {
                String name = compound.group(1);
                String op = compound.group(2);
                String rhs = raw.substring(lead + compound.start(3), lead + compound.end(3));
                String current = vars.getOrDefault(name, "0");
                Double value = evalArithmetic("(" + current + ") " + op + " (" + rhs + ")", vars);
                if (value != null) {
                    vars.put(name, truncate(formatNumber(value)));
                }
                continue;
            }
            Matcher assign = ASSIGN.matcher(trimmedMasked);
            if (assign.matches()) {
                String name = assign.group(1);
                String value = raw.substring(lead + assign.start(2), lead + assign.end(2));
                vars.put(name, truncate(evaluate(value, vars)));
            }
            Matcher print = PRINT.matcher(trimmedMasked);
            if (print.matches()) {
                String args = raw.substring(lead + print.start(1), lead + print.end(1));
                pending.append(renderPrint(args, vars)).append('\n');
            }
        }
        Map<String, String> finals = new LinkedHashMap<>(vars);
        return new MockDebugTrace(frames, finals, pending.toString());
    }

    /**
     * 对整个源码做词法屏蔽：注释与字符串字面量（含跨行三引号 {@code """} / {@code '''}）
     * 的内容替换为占位符，返回与原文逐字符等长、换行结构不变的文本。
     *
     * <p>跨行跟踪三引号状态，避免“闭合行 {@code """; import os} 被当作字符串吞掉”
     * 导致的安全黑名单绕过；同时保证教学 docstring 中的关键字不参与判定。</p>
     */
    static String maskSource(String source) {
        if (source == null || source.isEmpty()) {
            return "";
        }
        String s = source.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder out = new StringBuilder(s.length());
        int n = s.length();
        int i = 0;
        char quote = 0;
        boolean triple = false;
        boolean comment = false;
        while (i < n) {
            char c = s.charAt(i);
            if (comment) {
                if (c == '\n') {
                    comment = false;
                    out.append('\n');
                } else {
                    out.append(' ');
                }
                i++;
                continue;
            }
            if (triple) {
                if (c == quote && i + 2 < n && s.charAt(i + 1) == quote && s.charAt(i + 2) == quote) {
                    out.append(c).append(c).append(c);
                    i += 3;
                    triple = false;
                    quote = 0;
                    continue;
                }
                if (c == '\\' && i + 1 < n) {
                    out.append(' ');
                    out.append(s.charAt(i + 1) == '\n' ? '\n' : ' ');
                    i += 2;
                    continue;
                }
                out.append(c == '\n' ? '\n' : '#');
                i++;
                continue;
            }
            if (quote != 0) {
                if (c == '\\' && i + 1 < n) {
                    out.append(' ').append(' ');
                    i += 2;
                    continue;
                }
                if (c == quote) {
                    out.append(quote);
                    quote = 0;
                    i++;
                    continue;
                }
                if (c == '\n') {
                    quote = 0;
                    out.append('\n');
                    i++;
                    continue;
                }
                out.append('#');
                i++;
                continue;
            }
            if (c == '#') {
                comment = true;
                out.append(' ');
                i++;
                continue;
            }
            if ((c == '"' || c == '\'') && i + 2 < n && s.charAt(i + 1) == c && s.charAt(i + 2) == c) {
                quote = c;
                triple = true;
                out.append(c).append(c).append(c);
                i += 3;
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                out.append(c);
                i++;
                continue;
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** print 参数求值：按顶层逗号拆参，逐参数识别 f-string，多参数以空格连接。 */
    private static String renderPrint(String args, Map<String, String> vars) {
        String raw = args.strip();
        if (raw.isEmpty()) {
            return "";
        }
        List<String> parts = splitTopLevel(raw, ',');
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(renderPrintArg(parts.get(i).strip(), vars));
        }
        return sb.toString();
    }

    private static String renderPrintArg(String arg, Map<String, String> vars) {
        String fstring = asFStringBody(arg);
        if (fstring != null) {
            return interpolate(fstring, vars);
        }
        return evaluate(arg, vars);
    }

    /** 若整体是一个 f-string 字面量，返回其引号内的内容；否则 null。 */
    private static String asFStringBody(String arg) {
        if (arg.length() < 3) {
            return null;
        }
        char prefix = arg.charAt(0);
        if (prefix != 'f' && prefix != 'F') {
            return null;
        }
        char q = arg.charAt(1);
        if (q != '"' && q != '\'') {
            return null;
        }
        if (arg.charAt(arg.length() - 1) != q) {
            return null;
        }
        return arg.substring(2, arg.length() - 1);
    }

    private static String interpolate(String template, Map<String, String> vars) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (c == '{' && i + 1 < template.length() && template.charAt(i + 1) == '{') {
                sb.append('{');
                i += 2;
            } else if (c == '}' && i + 1 < template.length() && template.charAt(i + 1) == '}') {
                sb.append('}');
                i += 2;
            } else if (c == '{') {
                int end = template.indexOf('}', i);
                if (end < 0) {
                    sb.append(template.substring(i));
                    break;
                }
                sb.append(evaluate(template.substring(i + 1, end), vars));
                i = end + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    /**
     * 最小表达式求值：字符串字面量、变量引用、四则运算（含普通分组括号）、
     * 字符串拼接，以及容器字面量（列表/元组/字典）。无法求值时返回原表达式文本。
     */
    static String evaluate(String expr, Map<String, String> vars) {
        String e = expr == null ? "" : expr.strip();
        if (e.isEmpty()) {
            return "";
        }
        // 整体是一个字符串字面量：必须确认引号在同一字面量内闭合，避免 "a" + "b" 被误剥
        String literal = asSingleStringLiteral(e);
        if (literal != null) {
            return literal;
        }
        // 纯变量引用：取当前值
        if (IDENTIFIER.matcher(e).matches()) {
            return vars.containsKey(e) ? vars.get(e) : e;
        }
        // 四则运算（含普通分组括号，如 (x + 2) 不再被当成容器）
        Double numeric = evalArithmetic(e, vars);
        if (numeric != null) {
            return formatNumber(numeric);
        }
        // 字符串拼接（+ 顶层拆分）
        List<String> plusParts = splitTopLevel(e, '+');
        if (plusParts.size() > 1) {
            StringBuilder sb = new StringBuilder();
            for (String part : plusParts) {
                sb.append(evaluate(part, vars));
            }
            return sb.toString();
        }
        // 容器字面量：列表 / 字典 / 元组（有顶层逗号的括号）
        if ((e.startsWith("[") && e.endsWith("]")) || (e.startsWith("{") && e.endsWith("}"))) {
            return resolveContainer(e, vars);
        }
        if (e.startsWith("(") && e.endsWith(")")
                && splitTopLevel(e.substring(1, e.length() - 1), ',').size() > 1) {
            return resolveContainer(e, vars);
        }
        return e;
    }

    /** 若整体是单个字符串字面量（首尾引号属于同一字面量），返回其内容；否则 null。 */
    private static String asSingleStringLiteral(String e) {
        if (e.length() < 2) {
            return null;
        }
        char q = e.charAt(0);
        if (q != '"' && q != '\'') {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < e.length(); i++) {
            char c = e.charAt(i);
            if (c == '\\' && i + 1 < e.length()) {
                sb.append(e.charAt(i + 1));
                i++;
                continue;
            }
            if (c == q) {
                return i == e.length() - 1 ? sb.toString() : null;
            }
            sb.append(c);
        }
        return null;
    }

    private static String resolveContainer(String literal, Map<String, String> vars) {
        String inner = literal.substring(1, literal.length() - 1).strip();
        if (inner.isEmpty()) {
            return literal;
        }
        List<String> parts = splitTopLevel(inner, ',');
        StringBuilder sb = new StringBuilder(literal.substring(0, 1));
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            String part = parts.get(i).strip();
            if (IDENTIFIER.matcher(part).matches() && vars.containsKey(part)) {
                sb.append(vars.get(part));
            } else {
                Double n = evalArithmetic(part, vars);
                sb.append(n != null ? formatNumber(n) : part);
            }
        }
        return sb.append(literal.charAt(literal.length() - 1)).toString();
    }

    /** 递归下降四则运算；含无法解析的记号时返回 null。 */
    private static Double evalArithmetic(String expr, Map<String, String> vars) {
        try {
            Parser parser = new Parser(expr, vars);
            double value = parser.parseExpression();
            parser.skipSpaces();
            return parser.atEnd() ? value : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String formatNumber(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value) && Math.abs(value) < 1e15) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /** 按顶层分隔符切分（忽略括号与引号内部的分隔符，并跳过转义引号）。 */
    private static List<String> splitTopLevel(String text, char delimiter) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        char quote = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < text.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '(' || c == '[' || c == '{') {
                depth++;
            } else if (c == ')' || c == ']' || c == '}') {
                depth--;
            } else if (c == delimiter && depth == 0) {
                parts.add(text.substring(start, i));
                start = i + 1;
            }
        }
        parts.add(text.substring(start));
        return parts;
    }

    static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_VALUE_LEN ? value : value.substring(0, MAX_VALUE_LEN);
    }

    /** 极简四则运算解析器：expr := term (('+'|'-') term)*；term := factor (('*'|'/'|'%') factor)*。 */
    private static final class Parser {
        private final String text;
        private final Map<String, String> vars;
        private int pos;

        Parser(String text, Map<String, String> vars) {
            this.text = text;
            this.vars = vars;
            this.pos = 0;
        }

        boolean atEnd() {
            skipSpaces();
            return pos >= text.length();
        }

        void skipSpaces() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        double parseExpression() {
            double value = parseTerm();
            while (true) {
                skipSpaces();
                if (pos >= text.length()) {
                    return value;
                }
                char op = text.charAt(pos);
                if (op != '+' && op != '-') {
                    return value;
                }
                pos++;
                double rhs = parseTerm();
                value = op == '+' ? value + rhs : value - rhs;
            }
        }

        private double parseTerm() {
            double value = parseFactor();
            while (true) {
                skipSpaces();
                if (pos >= text.length()) {
                    return value;
                }
                char op = text.charAt(pos);
                if (op != '*' && op != '/' && op != '%') {
                    return value;
                }
                pos++;
                double rhs = parseFactor();
                if ((op == '/' || op == '%') && rhs == 0) {
                    throw new ArithmeticException("division by zero");
                }
                value = switch (op) {
                    case '*' -> value * rhs;
                    case '/' -> value / rhs;
                    default -> value % rhs;
                };
            }
        }

        private double parseFactor() {
            skipSpaces();
            if (pos >= text.length()) {
                throw new IllegalStateException("unexpected end");
            }
            char c = text.charAt(pos);
            if (c == '-' || c == '+') {
                pos++;
                double v = parseFactor();
                return c == '-' ? -v : v;
            }
            if (c == '(') {
                pos++;
                double v = parseExpression();
                skipSpaces();
                if (pos >= text.length() || text.charAt(pos) != ')') {
                    throw new IllegalStateException("missing )");
                }
                pos++;
                return v;
            }
            if (Character.isDigit(c) || c == '.') {
                int start = pos;
                while (pos < text.length() && (Character.isDigit(text.charAt(pos)) || text.charAt(pos) == '.')) {
                    pos++;
                }
                return Double.parseDouble(text.substring(start, pos));
            }
            if (Character.isJavaIdentifierStart(c)) {
                int start = pos;
                while (pos < text.length() && Character.isJavaIdentifierPart(text.charAt(pos))) {
                    pos++;
                }
                String name = text.substring(start, pos);
                String raw = vars.get(name);
                if (raw == null) {
                    throw new IllegalStateException("unknown identifier " + name);
                }
                try {
                    return Double.parseDouble(raw.strip());
                } catch (NumberFormatException ex) {
                    throw new IllegalStateException("not numeric " + name);
                }
            }
            throw new IllegalStateException("unexpected char " + c);
        }
    }

    private static MockDebugTrace linkedList(boolean accumulate) {
        List<Frame> frames = new ArrayList<>();
        frames.add(new Frame(1, Map.of()));
        frames.add(new Frame(6, Map.of()));
        frames.add(new Frame(7, Map.of("head", "Node(10)")));
        frames.add(new Frame(8, linkedLocals("Node(10)", null)));
        int total = 0;
        for (int value : List.of(10, 20, 30)) {
            String curr = "Node(" + value + ")";
            var before = linkedLocals(curr, total);
            frames.add(new Frame(9, before));
            frames.add(new Frame(10, before));
            total = accumulate ? total + value : value;
            var after = linkedLocals(curr, total);
            frames.add(new Frame(11, after));
            frames.add(new Frame(12, after, "visit: " + value + " total: " + total + "\n"));
        }
        var finalLocals = linkedLocals("None", total);
        frames.add(new Frame(9, finalLocals));
        frames.add(new Frame(13, finalLocals));
        return new MockDebugTrace(frames, finalLocals, "done, sum = " + total + "\n");
    }

    private static Map<String, String> linkedLocals(String curr, Integer total) {
        return total == null ? Map.of("head", "Node(10)", "curr", curr)
                : Map.of("head", "Node(10)", "curr", curr, "total", total.toString());
    }

    private static MockDebugTrace array() {
        List<Frame> frames = new ArrayList<>();
        Map<String, String> nums = Map.of("nums", "[10, 20, 30, 40]");
        frames.add(new Frame(1, Map.of()));
        frames.add(new Frame(2, nums));
        int total = 0;
        int index = 0;
        String output = "";
        Map<String, String> locals = Map.of("nums", nums.get("nums"), "total", "0");
        for (int value : List.of(10, 20, 30, 40)) {
            frames.add(new Frame(3, locals, output));
            frames.add(new Frame(4, arrayLocals(nums, index, value, total)));
            total += value;
            locals = arrayLocals(nums, index, value, total);
            frames.add(new Frame(5, locals));
            output = "step " + index + ": val=" + value + ", total=" + total + "\n";
            index++;
        }
        frames.add(new Frame(3, locals, output));
        frames.add(new Frame(6, locals));
        return new MockDebugTrace(frames, locals, "final total = " + total + "\n");
    }

    private static Map<String, String> arrayLocals(Map<String, String> nums, int index, int value, int total) {
        return Map.of("nums", nums.get("nums"), "i", Integer.toString(index),
                "val", Integer.toString(value), "total", Integer.toString(total));
    }
}
