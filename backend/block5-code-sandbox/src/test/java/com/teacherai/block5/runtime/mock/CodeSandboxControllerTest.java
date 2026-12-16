package com.teacherai.block5.runtime.mock;

import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import com.teacherai.contract.lesson.CodeBlockDTO;
import com.teacherai.contract.lesson.LessonCodeQueryService;
import com.teacherai.contract.sandbox.CodeSessionDTO;
import com.teacherai.contract.sandbox.CreateCodeSessionRequest;
import com.teacherai.contract.sandbox.DebugCommandRequest;
import com.teacherai.contract.sandbox.DebugCommandType;
import com.teacherai.contract.sandbox.DebugEventDTO;
import com.teacherai.contract.sandbox.DebugEventType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 区块 5 代码沙箱 Mock 内核单元测试（本轮「单变量对照调试增强」必过用例）。
 *
 * <ol>
 *   <li>versionId + codeBlockId：断点 → 运行 PAUSED → 单步 → 继续 → 结束 COMPLETED 全流程；</li>
 *   <li>customCode 单变量变体：无 codeBlockId 亦可运行，locals 键序确定、跨多次运行稳定；</li>
 *   <li>死循环：RUN 立即推送带中文教学提示的 TIMEOUT，不空转；</li>
 *   <li>补充：越权关键字提交即被 40301 拦截；长值 locals 按 ≤200 字符截断。</li>
 * </ol>
 */
class CodeSandboxControllerTest {

    private static final String ARRAY_SOURCE = """
            nums = [10, 20, 30, 40]
            total = 0
            for i, val in enumerate(nums):
                total = total + val
                print(f"step {i}: val={val}, total={total}")
            print("final total =", total)
            """.stripTrailing();

    private static final String BASE_LINKED = """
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

    // 单变量对照变体：把累加改成覆盖赋值（同一份代码仅改 1 个运算符/写法）
    private static final String VARIANT_LINKED = BASE_LINKED.replace("total += curr.val", "total = curr.val");

    private static MockCodeSandboxController controllerWith(CodeBlockDTO... blocks) {
        StubLessonCodeQuery stub = new StubLessonCodeQuery();
        for (CodeBlockDTO block : blocks) {
            stub.put(block);
        }
        return new MockCodeSandboxController(stub);
    }

    private static String newSession(MockCodeSandboxController controller, CreateCodeSessionRequest req) {
        return controller.createSession(req).data().sessionId();
    }

    private static void command(MockCodeSandboxController controller, String sessionId,
                                DebugCommandType type, List<Integer> breakpoints) {
        controller.sendCommand(sessionId, new DebugCommandRequest(type, breakpoints));
    }

    /** 反复单步直到 COMPLETED / TIMEOUT / ERROR，返回全部事件。 */
    private static List<DebugEventDTO> stepToEnd(MockCodeSandboxController controller, String sessionId) {
        for (int guard = 0; guard < 500; guard++) {
            String status = controller.sendCommand(sessionId, new DebugCommandRequest(DebugCommandType.STEP, null))
                    .data().sessionStatus();
            if ("COMPLETED".equals(status) || "TIMEOUT".equals(status) || "ERROR".equals(status)) {
                break;
            }
        }
        return controller.eventHistory(sessionId);
    }

    private static String signature(List<DebugEventDTO> events) {
        StringBuilder sb = new StringBuilder();
        for (DebugEventDTO e : events) {
            sb.append(e.eventType()).append('@').append(e.currentLine()).append('=')
                    .append(new java.util.TreeMap<>(e.locals())).append('|').append(e.stdoutDelta()).append('\n');
        }
        return sb.toString();
    }

    private static void assertLocalsSorted(Map<String, String> locals) {
        List<String> keys = new ArrayList<>(locals.keySet());
        List<String> sorted = new ArrayList<>(keys);
        sorted.sort(Comparator.naturalOrder());
        assertThat(keys).as("locals 键序必须按变量名升序稳定").isEqualTo(sorted);
    }

    @Test
    @DisplayName("① versionId + codeBlockId：断点→运行→单步→继续→结束 全流程")
    void blockIdFullFlow() {
        MockCodeSandboxController controller = controllerWith(
                new CodeBlockDTO("v1", "arr", "数组求和", "python", ARRAY_SOURCE));
        String sid = newSession(controller,
                new CreateCodeSessionRequest("v1", "arr", null, null));
        assertThat(sid).isNotBlank();

        // 设置第 3 行断点并运行 → 恰在第 3 行 PAUSED，带回 nums / total
        command(controller, sid, DebugCommandType.SET_BREAKPOINT, List.of(3));
        command(controller, sid, DebugCommandType.RUN, null);
        DebugEventDTO firstPause = lastEvent(controller, sid);
        assertThat(firstPause.eventType()).isEqualTo(DebugEventType.PAUSED);
        assertThat(firstPause.currentLine()).isEqualTo(3);
        assertThat(firstPause.locals()).containsKeys("nums", "total");
        assertLocalsSorted(firstPause.locals());

        // 单步 → 第 4 行 PAUSED，带回 i / val / total
        command(controller, sid, DebugCommandType.STEP, null);
        DebugEventDTO stepPause = lastEvent(controller, sid);
        assertThat(stepPause.eventType()).isEqualTo(DebugEventType.PAUSED);
        assertThat(stepPause.currentLine()).isEqualTo(4);
        assertThat(stepPause.locals()).containsKeys("i", "val", "total");
        assertLocalsSorted(stepPause.locals());

        // 继续直到结束
        for (int guard = 0; guard < 50; guard++) {
            String status = controller.sendCommand(sid,
                    new DebugCommandRequest(DebugCommandType.CONTINUE, null)).data().sessionStatus();
            if ("COMPLETED".equals(status)) {
                break;
            }
        }
        DebugEventDTO completed = lastEvent(controller, sid);
        assertThat(completed.eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(completed.locals()).containsEntry("total", "100");

        // 清理会话
        assertThat(controller.closeSession(sid).data().closed()).isTrue();
        assertThat(controller.eventHistory(sid)).isEmpty();
    }

    @Test
    @DisplayName("② customCode 单变量变体：无 codeBlockId 可运行，locals 键序稳定且跨运行一致")
    void customVariantStableLocals() {
        MockCodeSandboxController controller = controllerWith();

        // 变体：仅传 customCode（不带 versionId / codeBlockId），应正常创建、不报 40406
        String variantA = newSession(controller,
                new CreateCodeSessionRequest(null, null, VARIANT_LINKED, "python"));
        List<DebugEventDTO> eventsA = stepToEnd(controller, variantA);
        assertThat(controller.eventHistory(variantA)).isNotEmpty();

        String variantB = newSession(controller,
                new CreateCodeSessionRequest(null, null, VARIANT_LINKED, "python"));
        List<DebugEventDTO> eventsB = stepToEnd(controller, variantB);

        // 稳定性：同一 customCode 两次运行的完整事件序列（含 locals 顺序与值）完全一致
        assertThat(signature(eventsB)).isEqualTo(signature(eventsA));

        // 所有 PAUSED / COMPLETED 的 locals 键序升序
        for (DebugEventDTO e : eventsA) {
            assertLocalsSorted(e.locals());
        }
        DebugEventDTO variantDone = eventsA.get(eventsA.size() - 1);
        assertThat(variantDone.eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(variantDone.locals()).containsEntry("total", "30");

        // 对照：原代码块（累加）结果应为 60，体现单变量差异
        String base = newSession(controller,
                new CreateCodeSessionRequest(null, null, BASE_LINKED, "python"));
        List<DebugEventDTO> baseEvents = stepToEnd(controller, base);
        DebugEventDTO baseDone = baseEvents.get(baseEvents.size() - 1);
        assertThat(baseDone.locals()).containsEntry("total", "60");
    }

    @Test
    @DisplayName("③ 死循环：RUN 立即推送带中文教学提示的 TIMEOUT，不空转")
    void infiniteLoopTimesOut() {
        MockCodeSandboxController controller = controllerWith();
        String sid = newSession(controller,
                new CreateCodeSessionRequest(null, null, "while True:\n    pass", "python"));

        command(controller, sid, DebugCommandType.RUN, null);
        DebugEventDTO timeout = lastEvent(controller, sid);
        assertThat(timeout.eventType()).isEqualTo(DebugEventType.TIMEOUT);
        assertThat(timeout.message()).contains("超时").contains("死循环").contains("沙箱已安全中止");
        assertThat(controller.sendCommand(sid, new DebugCommandRequest(DebugCommandType.STEP, null))
                .data().sessionStatus()).isEqualTo("TIMEOUT");
    }

    @Test
    @DisplayName("补充：越权关键字提交即被 40301 拦截")
    void blacklistedCodeRejected() {
        MockCodeSandboxController controller = controllerWith();
        assertThatThrownBy(() -> controller.createSession(
                new CreateCodeSessionRequest(null, null, "import os\nprint(os.getcwd())", "python")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SANDBOX_SECURITY_BLOCKED);
    }

    @Test
    @DisplayName("补充：locals 单值按 ≤200 字符截断")
    void localsValueTruncated() {
        MockCodeSandboxController controller = controllerWith();
        String longLiteral = "\"" + "a".repeat(260) + "\"";
        String sid = newSession(controller,
                new CreateCodeSessionRequest(null, null, "big = " + longLiteral + "\n", "python"));
        List<DebugEventDTO> events = stepToEnd(controller, sid);
        DebugEventDTO done = events.get(events.size() - 1);
        assertThat(done.locals()).containsKey("big");
        assertThat(done.locals().get("big")).hasSize(200);
    }

    @Test
    @DisplayName("评审①：字符串字面量里的 while True / 1/0 不得触发熔断")
    void literalsDoNotTriggerBreakdown() {
        MockCodeSandboxController controller = controllerWith();

        String loopText = newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"while True\")\n", "python"));
        List<DebugEventDTO> loopEvents = stepToEnd(controller, loopText);
        assertThat(loopEvents).noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT);
        assertThat(loopEvents.get(loopEvents.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(loopEvents.get(loopEvents.size() - 1).stdoutDelta()).contains("while True");

        String divText = newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"1/0\")\n", "python"));
        List<DebugEventDTO> divEvents = stepToEnd(controller, divText);
        assertThat(divEvents).noneMatch(e -> e.eventType() == DebugEventType.ERROR);
        assertThat(divEvents.get(divEvents.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(divEvents.get(divEvents.size() - 1).stdoutDelta()).contains("1/0");

        // 注释里的关键字同样不应触发
        String comment = newSession(controller,
                new CreateCodeSessionRequest(null, null, "# while True: pass\nprint(\"ok\")\n", "python"));
        assertThat(stepToEnd(controller, comment))
                .noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT);
    }

    @Test
    @DisplayName("评审②：单变量对照需解析变量引用，x=1→2 输出应随之为 1→2")
    void variantResolvesVariableReference() {
        MockCodeSandboxController controller = controllerWith();
        String template = "x = %s\ny = x\nprint(y)\n";

        List<DebugEventDTO> first = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, template.formatted("1"), "python")));
        List<DebugEventDTO> second = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, template.formatted("2"), "python")));

        assertThat(first.get(first.size() - 1).stdoutDelta()).contains("1");
        assertThat(second.get(second.size() - 1).stdoutDelta()).contains("2");
        assertThat(first.get(first.size() - 1).stdoutDelta()).isNotEqualTo(second.get(second.size() - 1).stdoutDelta());
        // y 应当是 x 的值，而不是字符串 "x"
        assertThat(second.get(second.size() - 1).locals()).containsEntry("y", "2");
    }

    @Test
    @DisplayName("评审③：stdout 按 UTF-8 字节截断，6000 个汉字不超过 16KB")
    void stdoutCappedByUtf8Bytes() {
        MockCodeSandboxController controller = controllerWith();
        String sid = newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"" + "汉".repeat(6000) + "\")\n", "python"));
        List<DebugEventDTO> events = stepToEnd(controller, sid);
        DebugEventDTO done = events.get(events.size() - 1);
        int bytes = done.stdoutDelta().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        assertThat(bytes).isLessThanOrEqualTo(16 * 1024);
        // 截断不应把多字节字符劈开
        assertThat(done.stdoutDelta()).doesNotContain("\uFFFD");
    }

    @Test
    @DisplayName("补充：事件历史有上限，不会无限增长")
    void eventHistoryIsBounded() {
        MockCodeSandboxController controller = controllerWith();
        String sid = newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 0\n".repeat(300), "python"));
        stepToEnd(controller, sid);
        assertThat(controller.eventHistory(sid).size()).isLessThanOrEqualTo(200);
    }

    @Test
    @DisplayName("补充：超过模拟行数上限的代码给出明确中文提示")
    void tooLongSourceRejected() {
        MockCodeSandboxController controller = controllerWith();
        String huge = "x = 1\n".repeat(5001);
        assertThatThrownBy(() -> controller.createSession(
                new CreateCodeSessionRequest(null, null, huge, "python")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("超过模拟上限");
    }


    @Test
    @DisplayName("复审①：跨行三引号不得绕过安全预检")
    void tripleQuotedStringDoesNotBypassBlacklist() {
        MockCodeSandboxController controller = controllerWith();
        String src = "x = \"\"\"\n\"\"\"; import os\nprint(os.getcwd())";
        assertThatThrownBy(() -> controller.createSession(
                new CreateCodeSessionRequest(null, null, src, "python")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SANDBOX_SECURITY_BLOCKED);
    }

    @Test
    @DisplayName("复审①：教学 docstring 里的 while True 不得误判 TIMEOUT")
    void docstringDoesNotTriggerTimeout() {
        MockCodeSandboxController controller = controllerWith();
        String src = "\"\"\"\n本例演示 while True 死循环\n\"\"\"\nx = 1\nprint(x)";
        String sid = newSession(controller, new CreateCodeSessionRequest(null, null, src, "python"));
        List<DebugEventDTO> events = stepToEnd(controller, sid);
        assertThat(events).noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT);
        assertThat(events.get(events.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(events.get(events.size() - 1).stdoutDelta()).contains("1");
    }

    @Test
    @DisplayName("复审①：词边界——正常代码不得误熔断，带空格 1 / 0 要判 ERROR")
    void wordBoundaryMatching() {
        MockCodeSandboxController controller = controllerWith();
        String[] normal = {
                "x = 1\nwhile 10 > x:\n    x += 1\n",
                "praise = 1\nprint(praise)\n",
                "x = 1/0.5\nprint(x)\n",
                "def is_open():\n    pass\n"
        };
        for (String src : normal) {
            String sid = newSession(controller, new CreateCodeSessionRequest(null, null, src, "python"));
            List<DebugEventDTO> ev = stepToEnd(controller, sid);
            assertThat(ev).noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT
                    || e.eventType() == DebugEventType.ERROR);
        }
        String div = newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1 / 0\n", "python"));
        List<DebugEventDTO> divEv = stepToEnd(controller, div);
        assertThat(divEv.get(divEv.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);
    }

    @Test
    @DisplayName("复审③：恒真循环（含浮点/十六进制）必须熔断 TIMEOUT")
    void truthyWhileLoopTimesOut() {
        MockCodeSandboxController controller = controllerWith();
        String[] infinite = {
                "while 1.0:\n    pass\n",
                "while True:\n    pass\n",
                "while 0x1:\n    pass\n",
                "while 1:\n    pass\n"
        };
        for (String src : infinite) {
            String sid = newSession(controller, new CreateCodeSessionRequest(null, null, src, "python"));
            List<DebugEventDTO> ev = stepToEnd(controller, sid);
            assertThat(ev.get(ev.size() - 1).eventType())
                    .as("源码应判定为死循环: %s", src)
                    .isEqualTo(DebugEventType.TIMEOUT);
        }
        // 有限循环：条件非恒真字面量，不得熔断
        String finite = newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\nwhile 10 > x:\n    x += 1\n", "python"));
        assertThat(stepToEnd(controller, finite))
                .noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT);
    }

    @Test
    @DisplayName("复审②：除零需数值化判断——1/0.0 判 ERROR，8 / 0x2 正常")
    void divisionByZeroDetection() {
        MockCodeSandboxController controller = controllerWith();
        List<DebugEventDTO> zeroFloat = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(1/0.0)\n", "python")));
        assertThat(zeroFloat.get(zeroFloat.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);

        List<DebugEventDTO> hexTwo = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(8 / 0x2)\n", "python")));
        assertThat(hexTwo).noneMatch(e -> e.eventType() == DebugEventType.ERROR);

        List<DebugEventDTO> hexZero = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(8 / 0x0)\n", "python")));
        assertThat(hexZero.get(hexZero.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);
    }

    @Test
    @DisplayName("复审①：反斜杠续行字符串不得导致会话创建失败，且行号不错位")
    void lineContinuationStringSupported() {
        MockCodeSandboxController controller = controllerWith();
        String src = "print(\"ab\\\ncd\")";
        String sid = newSession(controller, new CreateCodeSessionRequest(null, null, src, "python"));
        List<DebugEventDTO> events = stepToEnd(controller, sid);
        assertThat(events).isNotEmpty();
        assertThat(events).noneMatch(e -> e.eventType() == DebugEventType.ERROR);
        assertThat(events.get(events.size() - 1).stdoutDelta()).contains("abcd");
        // 续行后仍按原文物理行号暂停（两行代码）
        assertThat(events.stream().map(DebugEventDTO::currentLine).filter(java.util.Objects::nonNull)
                .max(Integer::compareTo)).hasValue(2);
    }

    @Test
    @DisplayName("复审③：复合赋值与加法需保留操作数类型")
    void typedOperandsPreserved() {
        MockCodeSandboxController controller = controllerWith();

        List<DebugEventDTO> strConcat = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "s = \"a\"\ns += \"b\"\nprint(s)\n", "python")));
        assertThat(strConcat.get(strConcat.size() - 1).stdoutDelta()).contains("ab");

        List<DebugEventDTO> strVars = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "s = \"12\"\nt = \"3\"\ns += t\nprint(s)\n", "python")));
        assertThat(strVars.get(strVars.size() - 1).stdoutDelta()).contains("123");

        List<DebugEventDTO> listConcat = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print([1] + [2])\n", "python")));
        assertThat(listConcat.get(listConcat.size() - 1).stdoutDelta()).contains("[1, 2]");

        List<DebugEventDTO> lenSum = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(len([1,2]) + 1)\n", "python")));
        assertThat(lenSum.get(lenSum.size() - 1).stdoutDelta()).contains("3");
    }

    @Test
    @DisplayName("复审③：字符串转义 \\n 输出为真实换行")
    void escapeSequenceRendered() {
        MockCodeSandboxController controller = controllerWith();
        List<DebugEventDTO> events = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"a\\nb\")\n", "python")));
        assertThat(events.get(events.size() - 1).stdoutDelta()).contains("a\nb");
    }


    @Test
    @DisplayName("复审②：括号算术、字符串拼接、多参数 f-string 输出正确")
    void expressionRenderingFixes() {
        MockCodeSandboxController controller = controllerWith();

        List<DebugEventDTO> parensEvents = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "x = 1\ny = (x + 2)\nz = y + 1\nprint(y, z)\n", "python")));
        DebugEventDTO parens = parensEvents.get(parensEvents.size() - 1);
        assertThat(parens.stdoutDelta()).contains("3 4");
        assertThat(parens.locals()).containsEntry("y", "3").containsEntry("z", "4");

        List<DebugEventDTO> concatEvents = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "s = \"hello\" + \" world\"\nprint(s)\n", "python")));
        DebugEventDTO concat = concatEvents.get(concatEvents.size() - 1);
        assertThat(concat.stdoutDelta()).contains("hello world");
        assertThat(concat.locals()).containsEntry("s", "hello world");

        List<DebugEventDTO> fstrEvents = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "x = 1\nprint(f\"x={x}\", x)\n", "python")));
        DebugEventDTO fstr = fstrEvents.get(fstrEvents.size() - 1);
        assertThat(fstr.stdoutDelta()).contains("x=1 1");
    }

    @Test
    @DisplayName("复审②：支持 += / -= / *= 复合赋值")
    void compoundAssignmentSupported() {
        MockCodeSandboxController controller = controllerWith();
        List<DebugEventDTO> events = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "x = 1\nx += 2\nx *= 3\nprint(x)\n", "python")));
        DebugEventDTO done = events.get(events.size() - 1);
        assertThat(done.stdoutDelta()).contains("9");
        assertThat(done.locals()).containsEntry("x", "9");
    }

    @Test
    @DisplayName("后续加固①：f-string 内可执行表达式不得绕过安全预检与熔断，且不误伤字面量")
    void fstringExpressionsCheckedBySecurityAndGuards() {
        MockCodeSandboxController controller = controllerWith();

        String[] blocked = {
                "print(f\"{__import__('os').getcwd()}\")",
                "print(f\"{eval('1+1')}\")",
                "print(f\"\"\"{__import__('os').getcwd()}\"\"\")",
                "print(f\"{f'{eval(1)}'}\")"
        };
        for (String src : blocked) {
            assertThatThrownBy(() -> controller.createSession(
                    new CreateCodeSessionRequest(null, null, src, "python")))
                    .as("f-string 表达式应被安全黑名单拦截: %s", src)
                    .isInstanceOf(BusinessException.class)
                    .extracting(ex -> ((BusinessException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.SANDBOX_SECURITY_BLOCKED);
        }

        List<DebugEventDTO> fOpen = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(f\"{open('/etc/passwd').read()}\")", "python")));
        assertThat(fOpen.get(fOpen.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);

        List<DebugEventDTO> fDiv0 = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(f\"{1 / 0}\")", "python")));
        assertThat(fDiv0.get(fDiv0.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);

        // 字面量部分、转义双花括号与嵌套字符串仍安全放行
        List<DebugEventDTO> safeLoopText = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\nprint(f\"while True: {x}\")", "python")));
        assertThat(safeLoopText.get(safeLoopText.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(safeLoopText.get(safeLoopText.size() - 1).stdoutDelta()).contains("while True: 1");

        List<DebugEventDTO> escapedBraces = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(f\"{{eval('1')}}\")", "python")));
        assertThat(escapedBraces.get(escapedBraces.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(escapedBraces.get(escapedBraces.size() - 1).stdoutDelta()).contains("{eval('1')}");

        List<DebugEventDTO> nestedStr = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(f\"{'import os'}\")", "python")));
        assertThat(nestedStr.get(nestedStr.size() - 1).eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(nestedStr.get(nestedStr.size() - 1).stdoutDelta()).contains("import os");
    }

    @Test
    @DisplayName("后续加固②：注释尾反斜杠不误判续行，代码续行带尾空格正常求值")
    void commentTrailingBackslashNotContinuation() {
        MockCodeSandboxController controller = controllerWith();

        List<DebugEventDTO> commentBs = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "x = 1 # note \\\ny = 2\nprint(x, y)\n", "python")));
        DebugEventDTO done = commentBs.get(commentBs.size() - 1);
        assertThat(done.eventType()).isEqualTo(DebugEventType.COMPLETED);
        assertThat(done.locals()).containsEntry("x", "1").containsEntry("y", "2");
        assertThat(done.stdoutDelta()).contains("1 2");

        List<DebugEventDTO> codeCont = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null,
                        "x = 1 + \\   \n    2\nprint(x)\n", "python")));
        DebugEventDTO contDone = codeCont.get(codeCont.size() - 1);
        assertThat(contDone.locals()).containsEntry("x", "3");
        assertThat(contDone.stdoutDelta()).contains("3");
    }

    @Test
    @DisplayName("后续加固③：复合除零 /= 0、负十六进制除零与括号恒真循环熔断")
    void compoundDivZeroAndParenthesizedTruthyLoop() {
        MockCodeSandboxController controller = controllerWith();

        List<DebugEventDTO> compoundDiv0 = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 10\nx /= 0\nprint(x)\n", "python")));
        assertThat(compoundDiv0.get(compoundDiv0.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);

        List<DebugEventDTO> negHexZero = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1 / -0x0\nprint(x)\n", "python")));
        assertThat(negHexZero.get(negHexZero.size() - 1).eventType()).isEqualTo(DebugEventType.ERROR);

        List<DebugEventDTO> parenLoop = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "while (True):\n    pass\n", "python")));
        assertThat(parenLoop.get(parenLoop.size() - 1).eventType()).isEqualTo(DebugEventType.TIMEOUT);

        List<DebugEventDTO> dotFloatLoop = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "while 1.:\n    pass\n", "python")));
        assertThat(dotFloatLoop.get(dotFloatLoop.size() - 1).eventType()).isEqualTo(DebugEventType.TIMEOUT);

        List<DebugEventDTO> finiteParen = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\nwhile (x < 3):\n    x += 1\n", "python")));
        assertThat(finiteParen).noneMatch(e -> e.eventType() == DebugEventType.TIMEOUT);

        List<DebugEventDTO> formatPercent = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"%d\" % 0)\n", "python")));
        assertThat(formatPercent).noneMatch(e -> e.eventType() == DebugEventType.ERROR);
    }

    @Test
    @DisplayName("后续加固④：f-string 拼接/赋值/转义、元组拼接保留括号、不兼容加法回退原式")
    void fstringConcatAssignAndTypeSafety() {
        MockCodeSandboxController controller = controllerWith();

        List<DebugEventDTO> fConcat = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\nprint(f\"x={x}\" + \"!\")\n", "python")));
        assertThat(fConcat.get(fConcat.size() - 1).stdoutDelta()).contains("x=1!");

        List<DebugEventDTO> fAssign = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\ns = f\"x={x}\"\nprint(s)\n", "python")));
        DebugEventDTO fAssignDone = fAssign.get(fAssign.size() - 1);
        assertThat(fAssignDone.locals()).containsEntry("s", "x=1");
        assertThat(fAssignDone.stdoutDelta()).contains("x=1");

        List<DebugEventDTO> fEscape = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "x = 1\nprint(f\"a\\n{x}\")\n", "python")));
        assertThat(fEscape.get(fEscape.size() - 1).stdoutDelta()).contains("a\n1");

        List<DebugEventDTO> tupleAdd = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "a = (1, 2)\nb = (3, 4)\nprint(a + b)\n", "python")));
        assertThat(tupleAdd.get(tupleAdd.size() - 1).stdoutDelta()).contains("(1, 2, 3, 4)");

        List<DebugEventDTO> mismatchAdd = stepToEnd(controller, newSession(controller,
                new CreateCodeSessionRequest(null, null, "print(\"a\" + 1)\n", "python")));
        assertThat(mismatchAdd.get(mismatchAdd.size() - 1).stdoutDelta()).contains("a + 1").doesNotContain("a1");
    }


    private static DebugEventDTO lastEvent(MockCodeSandboxController controller, String sessionId) {
        List<DebugEventDTO> events = controller.eventHistory(sessionId);
        assertThat(events).isNotEmpty();
        return events.get(events.size() - 1);
    }

    /** 只读代码块桩：模拟区块 4 的 LessonCodeQueryService。 */
    private static final class StubLessonCodeQuery implements LessonCodeQueryService {
        private final Map<String, CodeBlockDTO> blocks = new HashMap<>();

        void put(CodeBlockDTO block) {
            blocks.put(block.versionId() + "/" + block.blockId(), block);
        }

        @Override
        public List<CodeBlockDTO> getCodeBlocks(String versionId) {
            return blocks.values().stream().filter(b -> b.versionId().equals(versionId)).toList();
        }

        @Override
        public Optional<CodeBlockDTO> getCodeBlock(String versionId, String blockId) {
            return Optional.ofNullable(blocks.get(versionId + "/" + blockId));
        }
    }
}
