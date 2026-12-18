package com.teacherai.block4;

import com.teacherai.block4.validator.LessonQualityGateValidator;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.CodePayloadDTO;
import com.teacherai.contract.lesson.CodeVariantDTO;
import com.teacherai.contract.lesson.ExerciseOptionDTO;
import com.teacherai.contract.lesson.ExercisePayloadDTO;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.LessonSnapshotDTO;
import com.teacherai.contract.lesson.QualityGateItemDTO;
import com.teacherai.contract.lesson.TermGlossDTO;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared deterministic lesson fixtures for the Block 4 quality gate, renderer and service tests.
 */
public final class TestLessons {

    public static final Instant FIXED_TIME = Instant.parse("2026-12-17T12:00:00Z");

    public static final String BASE_CODE = "nums = [10, 20, 30]\n"
            + "total = 0\n"
            + "for n in nums:\n"
            + "    total += n\n"
            + "print(total)";

    public static final String VARIANT_CODE = "nums = [10, 20, 30]\n"
            + "total = 0\n"
            + "for n in nums[::2]:\n"
            + "    total += n\n"
            + "print(total)";

    public static final TermGlossDTO TERM_TIME = new TermGlossDTO(
            "时间复杂度", "算法运行时间随输入规模增长的趋势", "像数包裹，包裹越多越慢");
    public static final TermGlossDTO TERM_SPACE = new TermGlossDTO(
            "空间复杂度", "算法运行额外占用内存随输入规模的变化", "像背包还能塞多少东西");
    public static final TermGlossDTO TERM_LOOP = new TermGlossDTO(
            "循环", "重复执行一段代码直到条件不成立", "像绕操场跑圈");
    public static final TermGlossDTO TERM_LIST = new TermGlossDTO(
            "链表", "节点通过指针串联的线性数据结构", "像寻宝图，每张纸条告诉你下一张在哪");

    private TestLessons() {
    }

    public static LessonCandidateDTO validCandidate() {
        return new LessonCandidateDTO(
                "单链表反转：用指针把链子接回去",
                List.of(
                        "能用自己的话解释 prev / cur / next 三个指针的分工",
                        "能独立预测循环结束后 total 的值并说明理由"),
                "大二计算机专业",
                45,
                validBlocks());
    }

    public static LessonCandidateDTO candidateWithBlocks(List<LessonBlockDTO> blocks) {
        return new LessonCandidateDTO(
                "单链表反转：用指针把链子接回去",
                List.of(
                        "能用自己的话解释 prev / cur / next 三个指针的分工",
                        "能独立预测循环结束后 total 的值并说明理由"),
                "大二计算机专业",
                45,
                blocks);
    }

    public static LessonCandidateDTO candidateWithBlocksAndObjectives(List<LessonBlockDTO> blocks,
                                                                      List<String> objectives) {
        return new LessonCandidateDTO("单链表反转：用指针把链子接回去", objectives, "大二计算机专业", 45, blocks);
    }

    public static List<LessonBlockDTO> validBlocks() {
        return List.of(introBlock(), knowledgeBlock(), codeBlock(), exerciseBlock(), summaryBlock());
    }

    public static LessonBlockDTO introBlock() {
        String markdown = "## 为什么要学习链表\n\n"
                + "先看 **数组** 的局限：插入元素需要移动大量数据，也要留意 **时间复杂度**。\n\n"
                + "- 数组：连续内存\n"
                + "- 链表：`next` 指针串联\n\n"
                + "> 本节用单链表反转串起指针操作。";
        return new LessonBlockDTO(
                "blk_intro_01", BlockType.INTRO, "一、课程引入", markdown,
                null, List.of("chunk-1"), "课程导入", "tip", null, List.of(TERM_TIME));
    }

    public static LessonBlockDTO knowledgeBlock() {
        String markdown = "## 指针反转的三步口诀\n\n"
                + "每一步只做三件事：\n\n"
                + "1. 先保存 `next` 指针\n"
                + "2. 把 `cur.next` 指向 `prev`\n"
                + "3. 推进 `prev` 与 `cur`\n\n"
                + "### 常见坑\n\n"
                + "如果先改 `cur.next`，后面的节点就找不到了。\n\n"
                + "```java\n"
                + "ListNode next = cur.next;\n"
                + "cur.next = prev;\n"
                + "prev = cur;\n"
                + "cur = next;\n"
                + "```";
        return new LessonBlockDTO(
                "blk_kp_01", BlockType.KNOWLEDGE, "二、指针反转", markdown,
                null, List.of("chunk-2"), "核心知识", "gotcha", null, List.of(TERM_SPACE, TERM_LIST));
    }

    public static LessonBlockDTO codeBlock() {
        CodeVariantDTO variant = new CodeVariantDTO(
                "v1",
                "步长改为 2",
                "第 3 行改为只取偶数下标元素",
                VARIANT_CODE,
                List.of(3),
                "只累加 10 和 30，输出 40，便于对比遍历范围对结果的影响。");
        CodePayloadDTO payload = new CodePayloadDTO(
                "python",
                BASE_CODE,
                List.of(2, 4),
                List.of(variant),
                "python lesson.py");
        return new LessonBlockDTO(
                "blk_code_01", BlockType.CODE, "三、代码对照实验",
                "先在草稿纸写出每一步的 `prev / cur / next` 三个指针。",
                payload,
                List.of("chunk-3"),
                "代码实验",
                null,
                null,
                List.of(new TermGlossDTO("时间复杂度", "", "就像数包裹，包裹越多越慢")));
    }

    public static LessonBlockDTO exerciseBlock() {
        ExercisePayloadDTO exercise = new ExercisePayloadDTO(
                "循环结束后 total 的值是多少？",
                List.of(
                        new ExerciseOptionDTO("A", "30"),
                        new ExerciseOptionDTO("B", "60"),
                        new ExerciseOptionDTO("C", "10")),
                "B",
                "循环会把 10、20、30 依次累加，因此 total 等于 60，答案是 B。",
                "先预测再点击选项");
        return new LessonBlockDTO(
                "blk_quiz_01", BlockType.EXERCISE, "四、预测自测",
                "先独立判断，再点击选项查看解析。",
                null, List.of("chunk-3"), "预测自测", "gotcha", exercise, List.of(TERM_LOOP));
    }

    public static LessonBlockDTO summaryBlock() {
        return new LessonBlockDTO(
                "blk_summary_01", BlockType.SUMMARY, "五、本课总结",
                "**一句话总结**：先保存 `next`，再反转指针，最后推进 `prev` 与 `cur`。",
                null, List.of("chunk-4"), "课堂总结", "tip", null, List.of(TERM_LIST));
    }

    public static LessonSnapshotDTO snapshotFor(LessonCandidateDTO candidate) {
        List<QualityGateItemDTO> gate = new LessonQualityGateValidator().validate(candidate);
        return new LessonSnapshotDTO(
                "ver-test-001",
                "proj-test",
                "lesson-test",
                3,
                "ver-test-000",
                candidate.title(),
                candidate.learningObjectives(),
                candidate.blocks(),
                "/api/versions/ver-test-001/preview",
                "测试提交：离线渲染",
                FIXED_TIME,
                aggregateGlossary(candidate.blocks()),
                gate);
    }

    public static LessonSnapshotDTO validSnapshot() {
        return snapshotFor(validCandidate());
    }

    /**
     * Mirrors the service's ordered, de-duplicated glossary aggregation for renderer tests.
     */
    public static List<TermGlossDTO> aggregateGlossary(List<LessonBlockDTO> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        Map<String, TermGlossDTO> merged = new LinkedHashMap<>();
        for (LessonBlockDTO block : blocks) {
            if (block == null || block.terms() == null) {
                continue;
            }
            for (TermGlossDTO term : block.terms()) {
                if (term == null || term.term() == null || term.term().isBlank()) {
                    continue;
                }
                String key = term.term().trim();
                TermGlossDTO existing = merged.get(key);
                if (existing == null) {
                    merged.put(key, new TermGlossDTO(key, term.formalDef(), term.plainAnalogy()));
                } else {
                    String formal = existing.formalDef() == null || existing.formalDef().isBlank()
                            ? term.formalDef() : existing.formalDef();
                    String plain = existing.plainAnalogy() == null || existing.plainAnalogy().isBlank()
                            ? term.plainAnalogy() : existing.plainAnalogy();
                    merged.put(key, new TermGlossDTO(key, formal, plain));
                }
            }
        }
        return List.copyOf(merged.values());
    }

    public static List<LessonBlockDTO> replaceBlock(List<LessonBlockDTO> blocks, int index, LessonBlockDTO replacement) {
        List<LessonBlockDTO> copy = new ArrayList<>(blocks);
        copy.set(index, replacement);
        return List.copyOf(copy);
    }

    public static LessonBlockDTO codeBlockWithPayload(CodePayloadDTO payload) {
        LessonBlockDTO base = codeBlock();
        return new LessonBlockDTO(
                base.blockId(), base.blockType(), base.title(), base.markdownContent(),
                payload, base.citedChunkIds(), base.sectionLabel(), base.calloutType(),
                base.exercisePayload(), base.terms());
    }

    public static LessonBlockDTO exerciseBlockWithPayload(ExercisePayloadDTO payload) {
        LessonBlockDTO base = exerciseBlock();
        return new LessonBlockDTO(
                base.blockId(), base.blockType(), base.title(), base.markdownContent(),
                base.codePayload(), base.citedChunkIds(), base.sectionLabel(), base.calloutType(),
                payload, base.terms());
    }

    public static List<LessonBlockDTO> blocksWithoutCitations() {
        return validBlocks().stream()
                .map(block -> new LessonBlockDTO(
                        block.blockId(), block.blockType(), block.title(), block.markdownContent(),
                        block.codePayload(), List.of(), block.sectionLabel(), block.calloutType(),
                        block.exercisePayload(), block.terms()))
                .toList();
    }
}
