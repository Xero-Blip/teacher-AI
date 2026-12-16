package com.teacherai.block5.runtime.mock;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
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
 *   <li>注释与字符串字面量（含跨行三引号、反斜杠续行）在扫描前被屏蔽，
 *       字面量里的 {@code while True} / {@code 1/0} 不会被误判为死循环或运行错误；</li>
 *   <li>赋值与 print 支持变量引用、整数/浮点/字符串字面量、容器字面量、
 *       {@code len()}、字符串拼接、列表拼接与 {@code + - * / %} 四则运算，
 *       并保留操作数类型，单变量对照可看到真实差异。</li>
 * </ul>
 */
record MockDebugTrace(List<Frame> frames, Map<String, String> finalLocals, String finalOutput) {

    private static final int MAX_VALUE_LEN = 200;
    /** 简单赋值：name = expr（排除 ==；复合赋值由 COMPOUND_ASSIGN 单独处理）。 */
    private static final Pattern ASSIGN = Pattern.compile("^([A-Za-z_]\\w*)\\s*=(?!=)(.+)$");
    /** 复合赋值：name += / -= / *= / /= expr。 */
    private static final Pattern COMPOUND_ASSIGN = Pattern.compile("^([A-Za-z_]\\w*)\\s*([+\\-*/])=\\s*(.+)$");
    /** 简单 print：print(expr)。 */
    private static final Pattern PRINT = Pattern.compile("^print\\((.+)\\)$");
    /** 仅由标识符构成的表达式，用于判定是否为纯变量引用。 */
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z_]\\w*$");
    /** len(...) 调用。 */
    private static final Pattern LEN_CALL = Pattern.compile("^len\\s*\\((.+)\\)$");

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

    /** 值类型，用于让单变量对照看到与 Python 一致的运算结果。 */
    enum Kind { NUMBER, STRING, LIST, UNKNOWN }

    /** 带类型的模拟值。 */
    record Val(Kind kind, String text) {
        static Val unknown(String text) {
            return new Val(Kind.UNKNOWN, text);
        }
    }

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
     *
     * <p>每个物理行都有暂停帧（行号与原文严格一致）；反斜杠续行的多条物理行在求值阶段
     * 合并为一条逻辑语句，输出归到该逻辑语句末尾。</p>
     */
    private static MockDebugTrace generic(String source) {
        String normalized = source == null ? "" : source.replace("\r\n", "\n").replace('\r', '\n');
        MaskScan scan = scanSource(normalized);
        List<String> rawLines = Arrays.asList(normalized.split("\\R", -1));
        List<String> maskedLines = Arrays.asList(scan.masked().split("\\R", -1));
        List<Frame> frames = new ArrayList<>();
        Map<String, String> vars = new LinkedHashMap<>();
        Map<String, Kind> kinds = new LinkedHashMap<>();
        StringBuilder pending = new StringBuilder();
        StringBuilder logicalRaw = new StringBuilder();
        StringBuilder logicalMasked = new StringBuilder();
        for (int index = 0; index < rawLines.size(); index++) {
            String raw = rawLines.get(index);
            String masked = maskedLines.get(index);
            boolean continuing = logicalMasked.length() > 0;
            if (!continuing && masked.isBlank()) {
                continue;
            }
            // 暂停点快照：当前行执行前的可见局部变量与已产生的输出
            frames.add(new Frame(index + 1, new LinkedHashMap<>(vars), pending.toString()));
            pending.setLength(0);
            Integer cut = scan.continuationCuts().get(index);
            if (cut != null) {
                int safeCut = Math.min(cut, Math.min(raw.length(), masked.length()));
                logicalRaw.append(raw, 0, safeCut);
                logicalMasked.append(masked, 0, safeCut);
            } else {
                logicalRaw.append(raw);
                logicalMasked.append(masked);
                applyStatement(logicalRaw.toString(), logicalMasked.toString(), vars, kinds, pending);
                logicalRaw.setLength(0);
                logicalMasked.setLength(0);
            }
        }
        if (logicalMasked.length() > 0) {
            applyStatement(logicalRaw.toString(), logicalMasked.toString(), vars, kinds, pending);
        }
        Map<String, String> finals = new LinkedHashMap<>(vars);
        return new MockDebugTrace(frames, finals, pending.toString());
    }

    /** 对一条逻辑语句做赋值 / 复合赋值 / print 推演。 */
    private static void applyStatement(String raw, String masked, Map<String, String> vars,
                                       Map<String, Kind> kinds, StringBuilder pending) {
        int lead = masked.length() - masked.stripLeading().length();
        String trimmed = masked.strip();
        Matcher compound = COMPOUND_ASSIGN.matcher(trimmed);
        if (compound.matches()) {
            String name = compound.group(1);
            String op = compound.group(2);
            String rhs = safeSub(raw, lead + compound.start(3), lead + compound.end(3));
            Val current = new Val(kinds.getOrDefault(name, Kind.UNKNOWN), vars.getOrDefault(name, "0"));
            Val result = applyOperator(op, current, evalVal(rhs, vars, kinds));
            vars.put(name, truncate(result.text()));
            kinds.put(name, result.kind());
            return;
        }
        Matcher assign = ASSIGN.matcher(trimmed);
        if (assign.matches()) {
            String name = assign.group(1);
            String value = safeSub(raw, lead + assign.start(2), lead + assign.end(2));
            Val result = evalVal(value, vars, kinds);
            vars.put(name, truncate(result.text()));
            kinds.put(name, result.kind());
            return;
        }
        Matcher print = PRINT.matcher(trimmed);
        if (print.matches()) {
            String args = safeSub(raw, lead + print.start(1), lead + print.end(1));
            pending.append(renderPrint(args, vars, kinds)).append('\n');
        }
    }

    private static String safeSub(String text, int start, int end) {
        int from = Math.max(0, Math.min(start, text.length()));
        int to = Math.max(from, Math.min(end, text.length()));
        return text.substring(from, to);
    }

    /** 词法扫描结果：与原文逐字符等长的掩码文本 + 真实反斜杠续行（排除注释内反斜杠）的截断列号。 */
    private record MaskScan(String masked, Map<Integer, Integer> continuationCuts) {
    }

    /** 词法扫描用的字符串上下文栈帧，支持跨行三引号、嵌套引号及 f-string {@code {...}} 表达式透传。 */
    private static final class StringCtx {
        final char quote;
        final boolean triple;
        final boolean fstring;
        int exprDepth;

        StringCtx(char quote, boolean triple, boolean fstring) {
            this.quote = quote;
            this.triple = triple;
            this.fstring = fstring;
        }
    }

    /**
     * 对整个源码做词法屏蔽：注释与普通字符串字面量（含跨行三引号 {@code """} / {@code '''}
     * 与反斜杠续行）的内容替换为占位符，返回与原文逐字符等长、换行结构不变的文本。
     *
     * <p>对于 f-string（{@code f"..."} / {@code rf"..."} / {@code f"""..."""}），字面量文本仍屏蔽，
     * 但 {@code {...}} 中的可执行表达式保持可见（内部嵌套字符串再按规则屏蔽），
     * 防止通过 {@code f"{__import__('os')}"} / {@code f"{eval(...)}"} / {@code f"{1/0}"} 绕过安全预检与熔断。</p>
     */
    static String maskSource(String source) {
        return scanSource(source).masked();
    }

    private static MaskScan scanSource(String source) {
        if (source == null || source.isEmpty()) {
            return new MaskScan("", Map.of());
        }
        return new SourceScanner(source.replace("\r\n", "\n").replace('\r', '\n')).scan();
    }

    /** 词法扫描器：拆分注释、字符串字面量（含三引号与 f-string）、代码态，保持低复杂度与严格下标对齐。 */
    private static final class SourceScanner {
        private final String s;
        private final StringBuilder out;
        private final Map<Integer, Integer> continuationCuts = new HashMap<>();
        private final Deque<StringCtx> stack = new ArrayDeque<>();
        private int pos;
        private int lineIndex;
        private int lineStart;
        private boolean comment;

        SourceScanner(String normalized) {
            this.s = normalized;
            this.out = new StringBuilder(normalized.length());
        }

        MaskScan scan() {
            while (pos < s.length()) {
                if (comment) {
                    stepComment();
                } else {
                    StringCtx top = stack.peek();
                    if (top != null && top.exprDepth == 0) {
                        stepStringLiteral(top);
                    } else {
                        stepCode(top);
                    }
                }
            }
            return new MaskScan(out.toString(), continuationCuts);
        }

        private void stepComment() {
            if (s.charAt(pos) == '\n') {
                comment = false;
                appendNewline();
            } else {
                out.append(' ');
                pos++;
            }
        }

        private void stepStringLiteral(StringCtx top) {
            char c = s.charAt(pos);
            if (top.triple && isTripleQuoteAt(pos, top.quote)) {
                out.append(c).append(c).append(c);
                pos += 3;
                stack.pop();
                return;
            }
            if (!top.triple && c == top.quote) {
                out.append(c);
                pos++;
                stack.pop();
                return;
            }
            if (c == '\\' && pos + 1 < s.length()) {
                stepStringEscape();
                return;
            }
            if (c == '\n') {
                if (!top.triple) {
                    unwindNonTriple(stack);
                }
                appendNewline();
                return;
            }
            if (top.fstring && stepFStringBrace(top, c)) {
                return;
            }
            out.append('#');
            pos++;
        }

        private void stepStringEscape() {
            char next = s.charAt(pos + 1);
            if (next == '\n') {
                // 续行（\ + 换行）必须保留换行并记录列号，避免与原文行号错位
                continuationCuts.put(lineIndex, pos - lineStart);
                out.append(' ');
                pos++;
                appendNewline();
                return;
            }
            out.append("  ");
            pos += 2;
        }

        private boolean stepFStringBrace(StringCtx top, char c) {
            if ((c == '{' || c == '}') && pos + 1 < s.length() && s.charAt(pos + 1) == c) {
                out.append("##");
                pos += 2;
                return true;
            }
            if (c == '{') {
                top.exprDepth = 1;
                out.append('{');
                pos++;
                return true;
            }
            return false;
        }

        private void stepCode(StringCtx top) {
            char c = s.charAt(pos);
            if (c == '\n') {
                if (top != null && !top.triple) {
                    unwindNonTriple(stack);
                }
                appendNewline();
                return;
            }
            if (top != null && top.exprDepth > 0 && (c == '{' || c == '}')) {
                top.exprDepth += (c == '{') ? 1 : -1;
                out.append(c);
                pos++;
                return;
            }
            if (c == '#') {
                comment = true;
                out.append(' ');
                pos++;
                return;
            }
            if (c == '\\' && isCodeContinuation(s, pos)) {
                continuationCuts.put(lineIndex, pos - lineStart);
                out.append(c);
                pos++;
                return;
            }
            if (c == '"' || c == '\'') {
                openString(c);
                return;
            }
            out.append(c);
            pos++;
        }

        private void openString(char quote) {
            boolean fstring = isFStringPrefix(s, pos);
            if (isTripleQuoteAt(pos, quote)) {
                stack.push(new StringCtx(quote, true, fstring));
                out.append(quote).append(quote).append(quote);
                pos += 3;
            } else {
                stack.push(new StringCtx(quote, false, fstring));
                out.append(quote);
                pos++;
            }
        }

        private boolean isTripleQuoteAt(int index, char quote) {
            return index + 2 < s.length()
                    && s.charAt(index) == quote
                    && s.charAt(index + 1) == quote
                    && s.charAt(index + 2) == quote;
        }

        private void appendNewline() {
            out.append('\n');
            pos++;
            lineIndex++;
            lineStart = pos;
        }
    }

    private static void unwindNonTriple(Deque<StringCtx> stack) {
        while (!stack.isEmpty() && !stack.peek().triple) {
            stack.pop();
        }
    }

    private static boolean isCodeContinuation(String s, int backslashIndex) {
        int j = backslashIndex + 1;
        while (j < s.length() && (s.charAt(j) == ' ' || s.charAt(j) == '\t')) {
            j++;
        }
        return j < s.length() && s.charAt(j) == '\n';
    }

    /** 判断引号前是否紧贴合法的 Python f-string 前缀（f / rf / fr，忽略大小写，且左侧为非标识符边界）。 */
    private static boolean isFStringPrefix(String s, int quoteIndex) {
        if (quoteIndex <= 0) {
            return false;
        }
        char p1 = Character.toLowerCase(s.charAt(quoteIndex - 1));
        int prefixStart;
        if (p1 == 'f') {
            boolean hasRawPrefix = quoteIndex >= 2 && Character.toLowerCase(s.charAt(quoteIndex - 2)) == 'r';
            prefixStart = quoteIndex - (hasRawPrefix ? 2 : 1);
        } else if (p1 == 'r' && quoteIndex >= 2 && Character.toLowerCase(s.charAt(quoteIndex - 2)) == 'f') {
            prefixStart = quoteIndex - 2;
        } else {
            return false;
        }
        return prefixStart == 0 || !isIdentChar(s.charAt(prefixStart - 1));
    }

    private static boolean isIdentChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_';
    }

    /** print 参数求值：按顶层逗号拆参，逐参数求值（含 f-string 及其拼接），多参数以空格连接。 */
    private static String renderPrint(String args, Map<String, String> vars, Map<String, Kind> kinds) {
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
            sb.append(evalVal(parts.get(i).strip(), vars, kinds).text());
        }
        return sb.toString();
    }

    /** 若整体是单个 f-string 字面量（首尾引号属于同一字面量），返回其引号内的内容；否则 null。 */
    private static String asFStringBody(String arg) {
        int quoteStart = fStringQuoteStart(arg);
        if (quoteStart < 0) {
            return null;
        }
        char q = arg.charAt(quoteStart);
        for (int i = quoteStart + 1; i < arg.length(); i++) {
            char c = arg.charAt(i);
            if (c == '\\' && i + 1 < arg.length()) {
                i++;
            } else if ((c == '{' || c == '}') && i + 1 < arg.length() && arg.charAt(i + 1) == c) {
                i++;
            } else if (c == '{') {
                int end = findMatchingBrace(arg, i);
                if (end < 0) {
                    return null;
                }
                i = end;
            } else if (c == q) {
                return i == arg.length() - 1 ? arg.substring(quoteStart + 1, arg.length() - 1) : null;
            }
        }
        return null;
    }

    private static int fStringQuoteStart(String arg) {
        if (arg.length() < 3) {
            return -1;
        }
        char c0 = Character.toLowerCase(arg.charAt(0));
        char c1 = Character.toLowerCase(arg.charAt(1));
        if (c0 == 'f' && (arg.charAt(1) == '"' || arg.charAt(1) == '\'')) {
            return 1;
        }
        if (((c0 == 'f' && c1 == 'r') || (c0 == 'r' && c1 == 'f'))
                && arg.length() >= 4 && (arg.charAt(2) == '"' || arg.charAt(2) == '\'')) {
            return 2;
        }
        return -1;
    }

    private static String interpolate(String template, boolean rawFString, Map<String, String> vars,
                                      Map<String, Kind> kinds) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < template.length()) {
            char c = template.charAt(i);
            if (!rawFString && c == '\\' && i + 1 < template.length()) {
                sb.append(unescapeChar(template.charAt(i + 1)));
                i += 2;
            } else if (c == '{' && i + 1 < template.length() && template.charAt(i + 1) == '{') {
                sb.append('{');
                i += 2;
            } else if (c == '}' && i + 1 < template.length() && template.charAt(i + 1) == '}') {
                sb.append('}');
                i += 2;
            } else if (c == '{') {
                int end = findMatchingBrace(template, i);
                if (end < 0) {
                    sb.append(template.substring(i));
                    break;
                }
                sb.append(evalVal(template.substring(i + 1, end), vars, kinds).text());
                i = end + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    private static int findMatchingBrace(String template, int openIndex) {
        int depth = 1;
        char quote = 0;
        for (int i = openIndex + 1; i < template.length(); i++) {
            char c = template.charAt(i);
            if (quote != 0) {
                if (c == '\\' && i + 1 < template.length()) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /** 求值并返回文本（保留原表达式文本作为未支持表达式的兜底）。 */
    static String evaluate(String expr, Map<String, String> vars, Map<String, Kind> kinds) {
        return evalVal(expr, vars, kinds).text();
    }

    /**
     * 最小带类型求值：字符串字面量、变量引用、{@code len()}、四则运算（含普通分组括号）、
     * 字符串/列表拼接，以及容器字面量。无法求值时返回带原表达式文本的 {@link Kind#UNKNOWN}。
     */
    static Val evalVal(String expr, Map<String, String> vars, Map<String, Kind> kinds) {
        String e = expr == null ? "" : expr.strip();
        if (e.isEmpty()) {
            return new Val(Kind.STRING, "");
        }
        String literal = asSingleStringLiteral(e);
        if (literal != null) {
            return new Val(Kind.STRING, literal);
        }
        String fBody = asFStringBody(e);
        if (fBody != null) {
            boolean rawFString = fStringQuoteStart(e) == 2;
            return new Val(Kind.STRING, interpolate(fBody, rawFString, vars, kinds));
        }
        if (IDENTIFIER.matcher(e).matches()) {
            if (vars.containsKey(e)) {
                return new Val(kinds.getOrDefault(e, Kind.UNKNOWN), vars.get(e));
            }
            return Val.unknown(e);
        }
        Val lenValue = evalLen(e, vars, kinds);
        if (lenValue != null) {
            return lenValue;
        }
        Double numeric = evalArithmetic(e, vars, kinds);
        if (numeric != null) {
            return new Val(Kind.NUMBER, formatNumber(numeric));
        }
        List<String> plusParts = splitTopLevel(e, '+');
        if (plusParts.size() > 1) {
            Val acc = evalVal(plusParts.get(0), vars, kinds);
            for (int i = 1; i < plusParts.size(); i++) {
                acc = addValues(acc, evalVal(plusParts.get(i), vars, kinds));
            }
            return acc;
        }
        if (isContainer(e)) {
            return new Val(Kind.LIST, renderContainer(e, vars, kinds));
        }
        return Val.unknown(e);
    }

    /** len(容器或字符串)：无法判定时返回 null。 */
    private static Val evalLen(String e, Map<String, String> vars, Map<String, Kind> kinds) {
        Matcher matcher = LEN_CALL.matcher(e);
        if (!matcher.matches()) {
            return null;
        }
        Val inner = evalVal(matcher.group(1), vars, kinds);
        if (inner.kind() == Kind.LIST) {
            String text = inner.text();
            if (text.length() < 2) {
                return null;
            }
            String body = text.substring(1, text.length() - 1).strip();
            return new Val(Kind.NUMBER, Integer.toString(body.isEmpty() ? 0 : splitTopLevel(body, ',').size()));
        }
        if (inner.kind() == Kind.STRING) {
            return new Val(Kind.NUMBER, Integer.toString(inner.text().length()));
        }
        return null;
    }

    /** 加法：严格保留操作数类型（数值相加 / 同类容器拼接 / 字符串拼接），不兼容类型回退原表达式。 */
    private static Val addValues(Val left, Val right) {
        if (left.kind() == Kind.NUMBER && right.kind() == Kind.NUMBER) {
            Double a = asNumber(left.text());
            Double b = asNumber(right.text());
            if (a != null && b != null) {
                return new Val(Kind.NUMBER, formatNumber(a + b));
            }
        }
        if (left.kind() == Kind.LIST && right.kind() == Kind.LIST) {
            String merged = concatSameContainers(left.text(), right.text());
            if (merged != null) {
                return new Val(Kind.LIST, merged);
            }
        }
        if (left.kind() == Kind.STRING && right.kind() == Kind.STRING) {
            return new Val(Kind.STRING, left.text() + right.text());
        }
        return Val.unknown(left.text() + " + " + right.text());
    }

    /** 复合赋值运算：+ 走类型化加法，其余仅支持数值，不支持时保留原值。 */
    private static Val applyOperator(String op, Val left, Val right) {
        if ("+".equals(op)) {
            return addValues(left, right);
        }
        Double a = asNumber(left.text());
        Double b = asNumber(right.text());
        if (left.kind() != Kind.NUMBER || right.kind() != Kind.NUMBER || a == null || b == null) {
            return Val.unknown(left.text());
        }
        return switch (op) {
            case "-" -> new Val(Kind.NUMBER, formatNumber(a - b));
            case "*" -> new Val(Kind.NUMBER, formatNumber(a * b));
            case "/" -> b == 0 ? Val.unknown(left.text()) : new Val(Kind.NUMBER, formatNumber(a / b));
            default -> Val.unknown(left.text());
        };
    }

    private static String concatSameContainers(String left, String right) {
        if (left.length() < 2 || right.length() < 2) {
            return null;
        }
        char open = left.charAt(0);
        char close = left.charAt(left.length() - 1);
        boolean listPair = open == '[' && close == ']' && right.charAt(0) == '[' && right.charAt(right.length() - 1) == ']';
        boolean tuplePair = open == '(' && close == ')' && right.charAt(0) == '(' && right.charAt(right.length() - 1) == ')';
        if (!listPair && !tuplePair) {
            return null;
        }
        String a = left.substring(1, left.length() - 1).strip();
        String b = right.substring(1, right.length() - 1).strip();
        if (a.isEmpty()) {
            return String.valueOf(open) + b + close;
        }
        if (b.isEmpty()) {
            return String.valueOf(open) + a + close;
        }
        return String.valueOf(open) + a + ", " + b + close;
    }

    private static Double asNumber(String text) {
        try {
            return Double.parseDouble(text.strip());
        } catch (NumberFormatException | NullPointerException ex) {
            return null;
        }
    }

    private static boolean isContainer(String e) {
        if ((e.startsWith("[") && e.endsWith("]")) || (e.startsWith("{") && e.endsWith("}"))) {
            return true;
        }
        return e.startsWith("(") && e.endsWith(")")
                && splitTopLevel(e.substring(1, e.length() - 1), ',').size() > 1;
    }

    private static String renderContainer(String literal, Map<String, String> vars, Map<String, Kind> kinds) {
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
            sb.append(evalVal(parts.get(i), vars, kinds).text());
        }
        return sb.append(literal.charAt(literal.length() - 1)).toString();
    }

    /** 若整体是单个字符串字面量（首尾引号属于同一字面量），返回反转义后的内容；否则 null。 */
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
                sb.append(unescapeChar(e.charAt(i + 1)));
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

    private static char unescapeChar(char c) {
        return switch (c) {
            case 'n' -> '\n';
            case 't' -> '\t';
            case 'r' -> '\r';
            case '0' -> '\0';
            default -> c;
        };
    }

    /** 递归下降四则运算；含无法解析的记号时返回 null。 */
    private static Double evalArithmetic(String expr, Map<String, String> vars, Map<String, Kind> kinds) {
        try {
            Parser parser = new Parser(expr, vars, kinds);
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

    /**
     * 极简四则运算解析器：expr := term (('+'|'-') term)*；term := factor (('*'|'/'|'%') factor)*。
     * 只接受数值型变量，字符串型变量不参与算术，避免 "12" + "3" 被算成 15。
     */
    private static final class Parser {
        private final String text;
        private final Map<String, String> vars;
        private final Map<String, Kind> kinds;
        private int pos;

        Parser(String text, Map<String, String> vars, Map<String, Kind> kinds) {
            this.text = text;
            this.vars = vars;
            this.kinds = kinds;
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
                if (kinds.getOrDefault(name, Kind.UNKNOWN) != Kind.NUMBER) {
                    throw new IllegalStateException("not numeric " + name);
                }
                Double value = asNumber(vars.get(name));
                if (value == null) {
                    throw new IllegalStateException("not numeric " + name);
                }
                return value;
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
