package com.teacherai.block4.render;

import com.teacherai.block4.TestLessons;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.CodePayloadDTO;
import com.teacherai.contract.lesson.CodeVariantDTO;
import com.teacherai.contract.lesson.ExerciseOptionDTO;
import com.teacherai.contract.lesson.ExercisePayloadDTO;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.LessonSnapshotDTO;
import com.teacherai.contract.lesson.TermGlossDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LessonHtmlRendererTest {

    private final LessonHtmlRenderer renderer = new LessonHtmlRenderer();

    private String validHtml() {
        return renderer.render(TestLessons.validSnapshot());
    }

    private static int count(String haystack, String needle) {
        int count = 0;
        int index = 0;
        while ((index = haystack.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }
        return count;
    }

    @Test
    void rendersLessonsLevelPageSkeletonAndDesignTokens() {
        String html = validHtml();

        assertTrue(html.startsWith("<!DOCTYPE html>"));
        assertTrue(html.contains("<html lang=\"zh-CN\">"));
        assertTrue(html.contains("<meta charset=\"UTF-8\">"));
        assertTrue(html.contains("<body data-gate=\"PASS\" data-version-id=\"ver-test-001\">"));
        assertTrue(html.contains("<div id=\"readingProgress\" aria-hidden=\"true\"></div>"));
        assertTrue(html.contains("<header class=\"lesson-head\">"));
        assertTrue(html.contains("<button type=\"button\" class=\"print-btn\" data-print>打印讲义</button>"));
        assertTrue(html.contains("<h1>单链表反转：用指针把链子接回去</h1>"));
        assertTrue(html.contains("<section class=\"outcomes\" aria-labelledby=\"outcomes-title\">"));
        assertTrue(html.contains("<li>能用自己的话解释 prev / cur / next 三个指针的分工</li>"));
        assertTrue(html.contains("<div class=\"layout\">"));
        assertTrue(html.contains("<main class=\"main-col\">"));
        assertTrue(html.contains("<aside class=\"toc-col\" aria-label=\"本课目录\">"));
        assertTrue(html.contains("<nav class=\"toc\">"));
        assertTrue(html.contains("<footer class=\"lesson-foot\">"));
        assertTrue(html.contains("<p class=\"eyebrow\">AI 互动式教学讲义</p>"));
        assertTrue(html.contains("<span class=\"chip\">第 3 版</span>"));
        assertTrue(html.contains("<span class=\"chip\">5 个教学块</span>"));
        assertTrue(html.contains("<span class=\"chip\">质量闸门通过</span>"));
        assertTrue(html.contains("版本 ver-test-001 · 第 3 版 · 修订说明：测试提交：离线渲染"));

        // Warm paper, pine ink, forest green outcomes and tip/gotcha callouts.
        assertTrue(html.contains("--paper: #f8f9f5;"));
        assertTrue(html.contains("--paper-alt: #eef2e9;"));
        assertTrue(html.contains("--ink: #203b32;"));
        assertTrue(html.contains("--forest: #267650;"));
        assertTrue(html.contains("--outcomes: #284d39;"));
        assertTrue(html.contains("--tip: #855619;"));
        assertTrue(html.contains("--gotcha: #a83e30;"));
        assertTrue(html.contains("--hard-shadow: 3px 3px 0 rgba(32, 59, 50, 0.16);"));
        assertTrue(html.contains("grid-template-columns: minmax(0, 760px) 170px;"));
        assertFalse(html.contains("{{"));
    }

    @Test
    void rendersMarkdownAsSemanticHtmlWithoutPreWrap() {
        String html = validHtml();

        assertTrue(html.contains("<h4>为什么要学习链表</h4>"));
        assertTrue(html.contains("<strong>数组</strong>"));
        assertTrue(html.contains("<li>数组：连续内存</li>"));
        assertTrue(html.contains("<li>链表：<code>next</code> 指针串联</li>"));
        assertTrue(html.contains("<blockquote>"));
        assertTrue(html.contains("<p>本节用单链表反转串起指针操作。</p>"));
        assertTrue(html.contains("</blockquote>"));

        assertTrue(html.contains("<h4>指针反转的三步口诀</h4>"));
        assertTrue(html.contains("<ol>"));
        assertTrue(html.contains("<li>先保存 <code>next</code> 指针</li>"));
        assertTrue(html.contains("<li>把 <code>cur.next</code> 指向 <code>prev</code></li>"));
        assertTrue(html.contains("<li>推进 <code>prev</code> 与 <code>cur</code></li>"));
        assertTrue(html.contains("<h5>常见坑</h5>"));
        assertTrue(html.contains("<pre><code class=\"language-java\">ListNode next = cur.next;\n"
                + "cur.next = prev;\nprev = cur;\ncur = next;</code></pre>"));

        assertFalse(html.contains("white-space:pre-wrap"));
        assertFalse(html.contains("white-space: pre-wrap"));
        assertFalse(html.contains("<p style="));

        MarkdownRenderer markdown = new MarkdownRenderer();
        String rendered = markdown.render("## 标题\n\n**粗体** 与 `行内`\n\n- 一\n- 二\n\n1. 甲\n2. 乙\n\n> 引用\n\n---");
        assertTrue(rendered.contains("<h4>标题</h4>"));
        assertTrue(rendered.contains("<strong>粗体</strong> 与 <code>行内</code>"));
        assertTrue(rendered.contains("<ul>\n<li>一</li>\n<li>二</li>\n</ul>"));
        assertTrue(rendered.contains("<ol>\n<li>甲</li>\n<li>乙</li>\n</ol>"));
        assertTrue(rendered.contains("<blockquote>\n<p>引用</p>\n</blockquote>"));
        assertTrue(rendered.contains("<hr>"));
    }

    @Test
    void rendersCodeCopyTabsChangedLinesAndRunHint() {
        String html = validHtml();

        assertTrue(html.contains("<div class=\"code-block\" data-code-block>"));
        assertTrue(html.contains("data-code-tab=\"base\">基础版本</button>"));
        assertTrue(html.contains("data-code-tab=\"v0\">步长改为 2</button>"));
        assertTrue(html.contains("<button type=\"button\" class=\"copy-btn\" data-copy-code>复制代码</button>"));
        assertTrue(html.contains("<div class=\"code-panel is-active\" data-code-panel=\"base\">"));
        assertTrue(html.contains("<div class=\"code-panel\" data-code-panel=\"v0\" hidden>"));
        assertTrue(html.contains("<span class=\"code-line is-changed\">for n in nums[::2]:</span>"));
        assertEquals(1, count(html, "class=\"code-line is-changed\""));
        assertTrue(html.contains("<span class=\"code-diff__label\">这次改了什么</span>第 3 行改为只取偶数下标元素</p>"));
        assertTrue(html.contains("<span class=\"code-diff__label\">预期差异</span>"
                + "只累加 10 和 30，输出 40，便于对比遍历范围对结果的影响。</p>"));
        assertTrue(html.contains("<span class=\"run-hint__label\">运行提示</span><code>python lesson.py</code>"));
        assertTrue(html.contains("navigator.clipboard"));
        assertTrue(html.contains("data-code-tab"));
        assertTrue(html.contains("data-code-panel"));
    }

    @Test
    void rendersQuizWithCorrectAnswerMetadataAndExpandableExplanation() {
        String html = validHtml();

        assertTrue(html.contains("<div class=\"quiz\" data-correct=\"B\">"));
        assertTrue(html.contains("<p class=\"quiz__question\">"));
        assertTrue(html.contains("total 的值是多少？</p>"));
        assertTrue(html.contains("class=\"quiz-option\" data-key=\"A\""));
        assertTrue(html.contains("class=\"quiz-option is-answer\" data-key=\"B\""));
        assertTrue(html.contains("class=\"quiz-option\" data-key=\"C\""));
        assertEquals(1, count(html, "class=\"quiz-option is-answer\""));
        assertEquals(1, count(html, "data-key=\"B\""));
        assertTrue(html.contains("<span class=\"quiz-option__key\">B</span>"));
        assertTrue(html.contains("<span class=\"quiz-option__text\">60</span>"));
        assertTrue(html.contains("<p class=\"quiz__feedback\" aria-live=\"polite\"></p>"));
        assertTrue(html.contains("<div class=\"quiz__explanation\" hidden>"));
        assertTrue(html.contains("<p><strong>正确答案：B</strong></p>"));
        assertTrue(html.contains("依次累加，因此 total 等于 60，答案是 B。"));
        assertTrue(html.contains("is-correct"));
        assertTrue(html.contains("is-wrong"));
        assertTrue(html.contains("quiz__explanation"));
    }

    @Test
    void aggregatesGlossaryInOrderAndWrapsTermsInBody() {
        String html = validHtml();

        assertTrue(html.contains("<section class=\"glossary\" id=\"glossary\" aria-labelledby=\"glossary-title\">"));
        assertEquals(4, count(html, "<dt>"));
        assertEquals(1, count(html, "<dt>时间复杂度</dt>"));
        assertTrue(html.contains("<dt>空间复杂度</dt>"));
        assertTrue(html.contains("<dt>链表</dt>"));
        assertTrue(html.contains("<dt>循环</dt>"));
        assertEquals(4, count(html, "glossary__label\">专业定义</span>"));
        assertEquals(4, count(html, "glossary__label\">大白话</span>"));
        assertTrue(html.contains("专业定义</span>算法运行时间随输入规模增长的趋势</p>"));
        assertTrue(html.contains("大白话</span>像数包裹，包裹越多越慢</p>"));
        assertFalse(html.contains("专业定义</span>—</p>"));

        String termButton = "<button type=\"button\" class=\"term\" aria-expanded=\"false\" "
                + "data-definition=\"算法运行时间随输入规模增长的趋势\" "
                + "data-plain=\"像数包裹，包裹越多越慢\">时间复杂度</button>";
        assertEquals(3, count(html, "class=\"term\""));
        assertTrue(html.contains(termButton));
        assertFalse(html.contains("tabindex=\"0\""));
        assertFalse(html.contains("role=\"note\""));
        assertTrue(html.contains("data-definition=\"算法运行时间随输入规模增长的趋势\""));

        assertEquals(5, count(html, "<li><a href=\"#sec-"));
        assertTrue(html.contains("<li><a href=\"#glossary\"><span class=\"toc__no\">06</span>"
                + "<span class=\"toc__text\">本课术语</span></a></li>"));
        assertTrue(html.indexOf("href=\"#sec-1\"") < html.indexOf("href=\"#sec-5\""));
        assertTrue(html.indexOf("href=\"#sec-5\"") < html.indexOf("href=\"#glossary\""));
    }

    @Test
    void wrapsTipAndGotchaCalloutsAroundBlocks() {
        String html = validHtml();

        assertEquals(2, count(html, "class=\"callout callout--tip\""));
        assertEquals(2, count(html, "class=\"callout callout--gotcha\""));
        assertTrue(html.contains("<div class=\"callout callout--tip\">"));
        assertTrue(html.contains("<div class=\"callout callout--gotcha\">"));
        assertTrue(html.contains("<section class=\"block block--intro\" id=\"sec-1\" data-block-id=\"blk_intro_01\">"));
        assertTrue(html.contains("<p class=\"block__eyebrow\">课程导入 <span class=\"block__type\">· INTRO</span></p>"));
    }

    @Test
    void escapesScriptAndImagePayloadInMarkdownTitlesTermsAndQuiz() {
        String payload = "<script>window.__xss=1</script>";
        String img = "<img src=x onerror=\"window.__xss=2\">";
        TermGlossDTO evilTerm = new TermGlossDTO(
                payload, "定义 " + payload, "大白话 \" onmouseover=\"alert(1)");

        LessonBlockDTO evilKnowledge = new LessonBlockDTO(
                "blk_xss_kp", BlockType.KNOWLEDGE, "标题 " + payload,
                "正文 " + payload + " " + img + "\n\n- **" + payload + "**\n\n术语 " + payload,
                null, List.of("chunk-xss"), "节 " + payload, "tip", null, List.of(evilTerm));

        CodeVariantDTO evilVariant = new CodeVariantDTO(
                "v0", "变体 " + payload, "改动 " + payload,
                "x = \"" + payload + "\"\nprint(x)", List.of(1), "预期 " + payload);
        CodePayloadDTO evilCodePayload = new CodePayloadDTO(
                "python", "print(\"" + payload + "\")\nx = 1", List.of(1),
                List.of(evilVariant), "运行 " + payload);
        LessonBlockDTO evilCode = new LessonBlockDTO(
                "blk_xss_code", BlockType.CODE, "代码 " + payload, "说明 " + img,
                evilCodePayload, List.of("chunk-xss"), "代码 " + payload, null, null, List.of(evilTerm));

        ExercisePayloadDTO evilQuiz = new ExercisePayloadDTO(
                "问题 " + payload + " " + img,
                List.of(new ExerciseOptionDTO("A", "选项 " + payload), new ExerciseOptionDTO("B", "选项 B")),
                "A\" onmouseover=\"window.__xss=3",
                "解析 " + payload + " " + img,
                "提示 " + payload);
        LessonBlockDTO evilExercise = new LessonBlockDTO(
                "blk_xss_quiz", BlockType.EXERCISE, "自测 " + payload, "自测正文 " + img,
                null, List.of("chunk-xss"), "自测 " + payload, "gotcha", evilQuiz, List.of(evilTerm));

        LessonCandidateDTO evilCandidate = new LessonCandidateDTO(
                "恶意 " + payload, List.of("目标一", "目标二 " + payload), "受众 " + payload, 45,
                List.of(evilKnowledge, evilCode, evilExercise));
        String html = renderer.render(TestLessons.snapshotFor(evilCandidate));
        String lower = html.toLowerCase(Locale.ROOT);

        assertEquals(1, count(lower, "<script"));
        assertFalse(html.contains("<img"));
        assertFalse(lower.contains("onerror=\"window.__xss"));
        assertFalse(html.contains("<script>window.__xss"));
        assertTrue(html.contains("&lt;script&gt;window.__xss=1&lt;/script&gt;"));
        assertTrue(html.contains("&lt;img src=x onerror=&quot;window.__xss=2&quot;&gt;"));
        assertTrue(html.contains("data-definition=\"定义 &lt;script&gt;window.__xss=1&lt;/script&gt;\""));
        assertTrue(html.contains("data-plain=\"大白话 &quot; onmouseover=&quot;alert(1)\""));
        assertTrue(html.contains("&lt;dt&gt;") || html.contains("&lt;script&gt;window.__xss=1&lt;/script&gt;</dt>"));
        assertEquals(1, count(html, "<dt>"));
        assertTrue(html.contains("data-correct=\"A&quot; onmouseover=&quot;window.__xss=3\""));
        assertTrue(html.contains("<p><strong>正确答案：A&quot; onmouseover=&quot;window.__xss=3</strong></p>"));
        assertTrue(html.contains("data-gate=\"FAIL\""));
    }

    @Test
    void printStylesExpandAnswersAndHideInteractiveChrome() {
        String html = validHtml();

        assertTrue(html.contains("@media print"));
        assertTrue(html.contains("#readingProgress,"));
        assertTrue(html.contains(".print-btn,"));
        assertTrue(html.contains(".code-panel[hidden]"));
        assertTrue(html.contains(".quiz__explanation[hidden]"));
        assertTrue(html.contains(".quiz-option.is-answer::after"));
        assertTrue(html.contains(".term::after"));
        assertTrue(html.contains("print-color-adjust: exact;"));
        assertTrue(html.contains("window.print();"));
        assertTrue(html.contains("data-print"));
    }

    @Test
    void outputIsDeterministicSelfContainedAndGateAware() {
        LessonSnapshotDTO snapshot = TestLessons.validSnapshot();
        String first = renderer.render(snapshot);
        String second = new LessonHtmlRenderer().render(snapshot);
        assertEquals(first, second);

        String lower = first.toLowerCase(Locale.ROOT);
        assertFalse(lower.contains("http://"));
        assertFalse(lower.contains("https://"));
        assertFalse(lower.contains("@import"));
        assertFalse(lower.contains("url("));
        assertFalse(lower.contains("<link"));
        assertFalse(lower.contains("src=\"http"));
        assertFalse(first.contains("{{"));
        assertEquals(1, count(lower, "<style"));
        assertEquals(1, count(lower, "<script"));

        String warnHtml = renderer.render(TestLessons.snapshotFor(
                TestLessons.candidateWithBlocks(TestLessons.blocksWithoutCitations())));
        assertTrue(warnHtml.contains("data-gate=\"WARN\""));
        assertTrue(warnHtml.contains("<span class=\"chip\">质量闸门通过 · 1 项提醒</span>"));

        LessonSnapshotDTO failing = TestLessons.snapshotFor(new LessonCandidateDTO(
                " ", List.of("目标一", "目标二"), "大二计算机专业", 45, TestLessons.validBlocks()));
        String failHtml = renderer.render(failing);
        assertTrue(failHtml.contains("data-gate=\"FAIL\""));
        assertTrue(failHtml.contains("<span class=\"chip\">质量闸门未通过 · 1 项</span>"));
    }

    @Test
    void rendersEscapedCitationBadgesOnTheMatchingBlock() {
        LessonBlockDTO base = TestLessons.knowledgeBlock();
        LessonBlockDTO citedKnowledge = new LessonBlockDTO(
                base.blockId(), base.blockType(), base.title(), base.markdownContent(),
                base.codePayload(),
                List.of("chunk-probe-428", "chunk-<script>window.__xss=9</script>"),
                base.sectionLabel(), base.calloutType(), base.exercisePayload(), base.terms());
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(
                TestLessons.replaceBlock(TestLessons.validBlocks(), 1, citedKnowledge));

        String html = renderer.render(TestLessons.snapshotFor(candidate));
        String lower = html.toLowerCase(Locale.ROOT);

        assertTrue(html.contains("<footer class=\"citations\" aria-label=\"证据引用\">"));
        assertTrue(html.contains("<span class=\"citations__label\">证据引用</span>"));
        assertTrue(html.contains("<span class=\"citation\"><sup class=\"citation__no\">1</sup>"
                + "<code class=\"citation__id\">chunk-probe-428</code></span>"));
        assertTrue(html.contains("chunk-&lt;script&gt;window.__xss=9&lt;/script&gt;"));
        assertFalse(html.contains("<script>window.__xss=9</script>"));
        assertEquals(1, count(html, "chunk-probe-428"));
        assertEquals(1, count(lower, "<script"));
        assertTrue(html.indexOf("id=\"sec-2\"") < html.indexOf("chunk-probe-428"));
        assertTrue(html.indexOf("chunk-probe-428") < html.indexOf("id=\"sec-3\""));
    }

    @Test
    void blockTermWithBlankDefinitionInheritsMergedGlossaryDefinition() {
        LessonBlockDTO summaryBase = TestLessons.summaryBlock();
        LessonBlockDTO summaryWithPartialTerm = new LessonBlockDTO(
                summaryBase.blockId(), summaryBase.blockType(), summaryBase.title(),
                "回顾一下时间复杂度与指针推进顺序。",
                summaryBase.codePayload(), summaryBase.citedChunkIds(),
                summaryBase.sectionLabel(), summaryBase.calloutType(), summaryBase.exercisePayload(),
                List.of(new TermGlossDTO(" 时间复杂度 ", "", "就像数包裹")));
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(
                TestLessons.replaceBlock(TestLessons.validBlocks(), 4, summaryWithPartialTerm));

        String html = renderer.render(TestLessons.snapshotFor(candidate));

        assertFalse(html.contains("data-definition=\"—\""));
        assertTrue(html.contains("<button type=\"button\" class=\"term\" aria-expanded=\"false\" "
                + "data-definition=\"算法运行时间随输入规模增长的趋势\" data-plain=\"就像数包裹\">时间复杂度</button>"));
    }

    @Test
    void nullOptionalSnapshotFieldsRenderWithoutThrowing() {
        LessonSnapshotDTO snapshot = new LessonSnapshotDTO(
                "ver-null", "proj-null", "lesson-null", 1, null,
                "空扩展字段课时", null, TestLessons.validBlocks(), null, null,
                TestLessons.FIXED_TIME, null, null);

        String html = renderer.render(snapshot);

        assertTrue(html.contains("data-gate=\"PASS\""));
        assertTrue(html.contains("<li>暂无学习目标</li>"));
        assertFalse(html.contains("id=\"glossary\""));
        assertFalse(html.contains("{{"));
    }
}
