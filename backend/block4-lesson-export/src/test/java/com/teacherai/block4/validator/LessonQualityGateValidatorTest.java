package com.teacherai.block4.validator;

import com.teacherai.block4.TestLessons;
import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.CodePayloadDTO;
import com.teacherai.contract.lesson.CodeVariantDTO;
import com.teacherai.contract.lesson.ExerciseOptionDTO;
import com.teacherai.contract.lesson.ExercisePayloadDTO;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.QualityGateItemDTO;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LessonQualityGateValidatorTest {

    private static final List<String> RULE_ORDER = List.of(
            LessonQualityGateValidator.TITLE_AND_OBJECTIVES,
            LessonQualityGateValidator.BLOCK_ID_UNIQUE,
            LessonQualityGateValidator.CONTENT_NON_EMPTY,
            LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID,
            LessonQualityGateValidator.EXERCISE_COMPLETE,
            LessonQualityGateValidator.CITATION_COVERAGE);

    private final LessonQualityGateValidator validator = new LessonQualityGateValidator();

    private static QualityGateItemDTO item(List<QualityGateItemDTO> items, String ruleId) {
        return items.stream().filter(i -> ruleId.equals(i.ruleId())).findFirst().orElseThrow();
    }

    private static LessonBlockDTO codeBlockWithPayload(CodePayloadDTO payload) {
        LessonBlockDTO base = TestLessons.codeBlock();
        return new LessonBlockDTO(
                base.blockId(), base.blockType(), base.title(), base.markdownContent(),
                payload, base.citedChunkIds(), base.sectionLabel(), base.calloutType(),
                base.exercisePayload(), base.terms());
    }

    private static LessonBlockDTO exerciseBlockWithPayload(ExercisePayloadDTO payload) {
        LessonBlockDTO base = TestLessons.exerciseBlock();
        return new LessonBlockDTO(
                base.blockId(), base.blockType(), base.title(), base.markdownContent(),
                base.codePayload(), base.citedChunkIds(), base.sectionLabel(), base.calloutType(),
                payload, base.terms());
    }

    @Test
    void validCandidatePassesAllSixRulesInDeterministicOrder() {
        List<QualityGateItemDTO> items = validator.validate(TestLessons.validCandidate());

        assertEquals(RULE_ORDER, items.stream().map(QualityGateItemDTO::ruleId).toList());
        assertTrue(items.stream().allMatch(i -> "PASS".equals(i.status())));
        assertTrue(items.stream().allMatch(i -> i.message() != null && !i.message().isBlank()));
        assertTrue(items.stream().allMatch(i -> i.fixHint() != null && i.fixHint().isEmpty()));
        assertFalse(validator.hasFailure(items));
        assertEquals(RULE_ORDER, validator.validateOrThrow(TestLessons.validCandidate())
                .stream().map(QualityGateItemDTO::ruleId).toList());
    }

    @Test
    void fewerThanTwoObjectivesIsWarnAndStillCommits() {
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocksAndObjectives(
                TestLessons.validBlocks(), List.of("唯一的一条学习目标"));

        List<QualityGateItemDTO> items = validator.validate(candidate);
        QualityGateItemDTO title = item(items, LessonQualityGateValidator.TITLE_AND_OBJECTIVES);

        assertEquals("WARN", title.status());
        assertTrue(title.message().contains("学习目标至少 2 条（当前 1 条）"));
        assertTrue(title.fixHint().contains("补充至少 2 条"));
        assertEquals(1, items.stream().filter(i -> "WARN".equals(i.status())).count());
        assertFalse(validator.hasFailure(items));
        List<QualityGateItemDTO> persisted = validator.validateOrThrow(candidate);
        assertEquals("WARN", item(persisted, LessonQualityGateValidator.TITLE_AND_OBJECTIVES).status());
    }

    @Test
    void blankTitleFailsWithExplainableBusinessError() {
        LessonCandidateDTO candidate = new LessonCandidateDTO(
                "   ", List.of("目标一", "目标二"), "大二计算机专业", 45, TestLessons.validBlocks());

        List<QualityGateItemDTO> items = validator.validate(candidate);
        QualityGateItemDTO title = item(items, LessonQualityGateValidator.TITLE_AND_OBJECTIVES);
        assertEquals("FAIL", title.status());
        assertTrue(title.message().contains("课时标题为空"));
        assertTrue(title.fixHint().contains("title"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateOrThrow(candidate));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("TITLE_AND_OBJECTIVES"));
        assertTrue(ex.getMessage().contains("修复建议"));
        @SuppressWarnings("unchecked")
        Map<String, Object> detail = (Map<String, Object>) ex.getDetail();
        assertTrue(((List<?>) detail.get("failedRules")).contains(LessonQualityGateValidator.TITLE_AND_OBJECTIVES));
        assertEquals(6, ((List<?>) detail.get("qualityGate")).size());
    }

    @Test
    void missingAndDuplicateBlockIdsFail() {
        LessonBlockDTO duplicate = new LessonBlockDTO(
                "blk_kp_01", BlockType.INTRO, "一、课程引入", "正文", null, List.of("chunk-1"));
        List<LessonBlockDTO> duplicated = TestLessons.replaceBlock(TestLessons.validBlocks(), 0, duplicate);
        QualityGateItemDTO duplicateItem = item(
                validator.validate(TestLessons.candidateWithBlocks(duplicated)),
                LessonQualityGateValidator.BLOCK_ID_UNIQUE);
        assertEquals("FAIL", duplicateItem.status());
        assertTrue(duplicateItem.message().contains("重复"));
        assertTrue(duplicateItem.message().contains("blk_kp_01"));

        LessonBlockDTO blankId = new LessonBlockDTO(
                "  ", BlockType.INTRO, "一、课程引入", "正文", null, List.of("chunk-1"));
        List<LessonBlockDTO> blank = TestLessons.replaceBlock(TestLessons.validBlocks(), 0, blankId);
        QualityGateItemDTO blankItem = item(
                validator.validate(TestLessons.candidateWithBlocks(blank)),
                LessonQualityGateValidator.BLOCK_ID_UNIQUE);
        assertEquals("FAIL", blankItem.status());
        assertTrue(blankItem.message().contains("缺少 blockId"));
        assertTrue(blankItem.fixHint().contains("40901"));
    }

    @Test
    void nonCodeBlockWithBlankMarkdownFailsButCodeBlockIsExempt() {
        LessonBlockDTO emptyIntro = new LessonBlockDTO(
                "blk_intro_01", BlockType.INTRO, "一、课程引入", "   ", null, List.of("chunk-1"));
        List<LessonBlockDTO> blocks = TestLessons.replaceBlock(TestLessons.validBlocks(), 0, emptyIntro);
        List<QualityGateItemDTO> items = validator.validate(TestLessons.candidateWithBlocks(blocks));
        QualityGateItemDTO content = item(items, LessonQualityGateValidator.CONTENT_NON_EMPTY);
        assertEquals("FAIL", content.status());
        assertTrue(content.message().contains("blk_intro_01"));

        LessonBlockDTO codeBase = TestLessons.codeBlock();
        LessonBlockDTO blankCodeMarkdown = new LessonBlockDTO(
                codeBase.blockId(), codeBase.blockType(), codeBase.title(), "   ",
                codeBase.codePayload(), codeBase.citedChunkIds(), codeBase.sectionLabel(),
                codeBase.calloutType(), codeBase.exercisePayload(), codeBase.terms());
        List<LessonBlockDTO> withBlankCode = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, blankCodeMarkdown);
        List<QualityGateItemDTO> passedItems = validator.validate(TestLessons.candidateWithBlocks(withBlankCode));
        assertEquals("PASS", item(passedItems, LessonQualityGateValidator.CONTENT_NON_EMPTY).status());
        assertFalse(validator.hasFailure(passedItems));
    }

    @Test
    void breakpointOutsideSourceLinesFailsWithLegalRangeFixHint() {
        CodePayloadDTO validPayload = TestLessons.codeBlock().codePayload();
        CodePayloadDTO badPayload = new CodePayloadDTO(
                "python", TestLessons.BASE_CODE, List.of(1, 6),
                validPayload.variants(), validPayload.runCommandHint());
        List<LessonBlockDTO> blocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, codeBlockWithPayload(badPayload));

        List<QualityGateItemDTO> items = validator.validate(TestLessons.candidateWithBlocks(blocks));
        QualityGateItemDTO code = item(items, LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
        assertEquals("FAIL", code.status());
        assertTrue(code.message().contains("suggestedBreakpoints 越界"));
        assertTrue(code.message().contains("1..5"));
        assertTrue(code.message().contains("6"));
        assertTrue(code.fixHint().contains("1..5"));
        assertTrue(code.fixHint().contains("[6]"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateOrThrow(TestLessons.candidateWithBlocks(blocks)));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("1..5"));
        @SuppressWarnings("unchecked")
        Map<String, Object> detail = (Map<String, Object>) ex.getDetail();
        assertTrue(((List<?>) detail.get("failedRules")).contains(LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID));
    }

    @Test
    void variantModifiedLinesOutsideSourceFailsWithUpperBoundFixHint() {
        CodeVariantDTO baseVariant = TestLessons.codeBlock().codePayload().variants().getFirst();
        CodeVariantDTO badVariant = new CodeVariantDTO(
                "v1", "步长改为 2", "改动说明", TestLessons.VARIANT_CODE,
                List.of(3, 6), baseVariant.expectedDiffNote());
        CodePayloadDTO badPayload = new CodePayloadDTO(
                "python", TestLessons.BASE_CODE, List.of(2, 4),
                List.of(badVariant), "python lesson.py");
        List<LessonBlockDTO> blocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, codeBlockWithPayload(badPayload));

        QualityGateItemDTO code = item(
                validator.validate(TestLessons.candidateWithBlocks(blocks)),
                LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
        assertEquals("FAIL", code.status());
        assertTrue(code.message().contains("modifiedLines 越界"));
        assertTrue(code.message().contains("1..5"));
        assertTrue(code.fixHint().contains("行号上限 5"));
        assertTrue(code.fixHint().contains("[6]"));

        CodeVariantDTO zeroLineVariant = new CodeVariantDTO(
                "v2", "零行号", "改动说明", TestLessons.VARIANT_CODE,
                List.of(0), baseVariant.expectedDiffNote());
        CodePayloadDTO zeroLinePayload = new CodePayloadDTO(
                "python", TestLessons.BASE_CODE, List.of(2, 4),
                List.of(zeroLineVariant), "python lesson.py");
        List<LessonBlockDTO> zeroBlocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, codeBlockWithPayload(zeroLinePayload));
        QualityGateItemDTO zeroItem = item(
                validator.validate(TestLessons.candidateWithBlocks(zeroBlocks)),
                LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
        assertEquals("FAIL", zeroItem.status());
        assertTrue(zeroItem.message().contains("[0]"));
    }

    @Test
    void codeBlockWithMissingSourceOrVariantSourceFails() {
        CodePayloadDTO noSource = new CodePayloadDTO("python", "  ", List.of(), List.of(), "python lesson.py");
        List<LessonBlockDTO> noSourceBlocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, codeBlockWithPayload(noSource));
        QualityGateItemDTO noSourceItem = item(
                validator.validate(TestLessons.candidateWithBlocks(noSourceBlocks)),
                LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
        assertEquals("FAIL", noSourceItem.status());
        assertTrue(noSourceItem.message().contains("缺少非空 sourceCode"));

        CodeVariantDTO baseVariant = TestLessons.codeBlock().codePayload().variants().getFirst();
        CodeVariantDTO blankVariant = new CodeVariantDTO(
                "v1", "空源码", "改动说明", "   ", List.of(), baseVariant.expectedDiffNote());
        CodePayloadDTO blankVariantPayload = new CodePayloadDTO(
                "python", TestLessons.BASE_CODE, List.of(2), List.of(blankVariant), "python lesson.py");
        List<LessonBlockDTO> blankVariantBlocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 2, codeBlockWithPayload(blankVariantPayload));
        QualityGateItemDTO blankVariantItem = item(
                validator.validate(TestLessons.candidateWithBlocks(blankVariantBlocks)),
                LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
        assertEquals("FAIL", blankVariantItem.status());
        assertTrue(blankVariantItem.message().contains("空源码"));
        assertTrue(blankVariantItem.message().contains("缺少非空 sourceCode"));
    }

    @Test
    void incompleteExerciseIsRejectedWithAllProblems() {
        ExercisePayloadDTO badExercise = new ExercisePayloadDTO(
                "只有一个选项的题",
                List.of(new ExerciseOptionDTO("A", "唯一选项")),
                "Z",
                "   ",
                "先预测");
        List<LessonBlockDTO> blocks = TestLessons.replaceBlock(
                TestLessons.validBlocks(), 3, exerciseBlockWithPayload(badExercise));

        List<QualityGateItemDTO> items = validator.validate(TestLessons.candidateWithBlocks(blocks));
        QualityGateItemDTO exercise = item(items, LessonQualityGateValidator.EXERCISE_COMPLETE);
        assertEquals("FAIL", exercise.status());
        assertTrue(exercise.message().contains("选项不足 2 个"));
        assertTrue(exercise.message().contains("correctKey=\"Z\" 不在选项中"));
        assertTrue(exercise.message().contains("缺少 explanation"));
        assertNotNull(exercise.fixHint());
        assertTrue(exercise.fixHint().contains("至少提供 2 个选项"));
        assertTrue(exercise.fixHint().contains("correctKey 必须是选项 key 之一"));
        assertTrue(exercise.fixHint().contains("explanation"));

        assertThrows(BusinessException.class,
                () -> validator.validateOrThrow(TestLessons.candidateWithBlocks(blocks)));
    }

    @Test
    void noCitationsIsWarnAndPersistedWithoutBlocking() {
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(TestLessons.blocksWithoutCitations());

        List<QualityGateItemDTO> items = validator.validate(candidate);
        QualityGateItemDTO citation = item(items, LessonQualityGateValidator.CITATION_COVERAGE);
        assertEquals("WARN", citation.status());
        assertEquals(LessonQualityGateValidator.NO_CITATION_SUGGESTION, citation.message());
        assertEquals(LessonQualityGateValidator.NO_CITATION_SUGGESTION, citation.fixHint());
        assertFalse(validator.hasFailure(items));
        List<QualityGateItemDTO> persisted = validator.validateOrThrow(candidate);
        assertEquals("WARN", item(persisted, LessonQualityGateValidator.CITATION_COVERAGE).status());
    }

    @Test
    void blankCitationsDoNotCountAsEvidence() {
        List<LessonBlockDTO> blocks = TestLessons.validBlocks().stream()
                .map(block -> new LessonBlockDTO(
                        block.blockId(), block.blockType(), block.title(), block.markdownContent(),
                        block.codePayload(), List.of(" ", "\t"), block.sectionLabel(), block.calloutType(),
                        block.exercisePayload(), block.terms()))
                .toList();

        QualityGateItemDTO citation = item(
                validator.validate(TestLessons.candidateWithBlocks(blocks)),
                LessonQualityGateValidator.CITATION_COVERAGE);
        assertEquals("WARN", citation.status());
        assertEquals(LessonQualityGateValidator.NO_CITATION_SUGGESTION, citation.message());
    }

    @Test
    void lineCountMatchesLfCrlfAndTrailingNewlineSemantics() {
        assertEquals(5, LessonQualityGateValidator.lineCount(TestLessons.BASE_CODE));
        assertEquals(5, LessonQualityGateValidator.lineCount(TestLessons.BASE_CODE + "\n"));
        assertEquals(5, LessonQualityGateValidator.lineCount(TestLessons.BASE_CODE.replace("\n", "\r\n")));
        assertEquals(1, LessonQualityGateValidator.lineCount("single line"));
        assertEquals(0, LessonQualityGateValidator.lineCount(""));
        assertEquals(0, LessonQualityGateValidator.lineCount(null));
    }

    @Test
    void missingKnowledgeBlockFailsContentRule() {
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(List.of(TestLessons.introBlock()));

        List<QualityGateItemDTO> items = validator.validate(candidate);
        QualityGateItemDTO content = item(items, LessonQualityGateValidator.CONTENT_NON_EMPTY);
        assertEquals("FAIL", content.status());
        assertTrue(content.message().contains("KNOWLEDGE"));
        assertTrue(content.fixHint().contains("KNOWLEDGE"));
        assertTrue(validator.hasFailure(items));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateOrThrow(candidate));
        assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("CONTENT_NON_EMPTY"));
        assertTrue(ex.getMessage().contains("修复建议"));
    }

    @Test
    void emptyOrBlankObjectivesFailWhileOneObjectiveRemainsWarn() {
        for (List<String> objectives : List.<List<String>>of(List.of(), List.of("   ", ""))) {
            LessonCandidateDTO candidate = TestLessons.candidateWithBlocksAndObjectives(
                    TestLessons.validBlocks(), objectives);

            QualityGateItemDTO title = item(
                    validator.validate(candidate), LessonQualityGateValidator.TITLE_AND_OBJECTIVES);
            assertEquals("FAIL", title.status());
            assertTrue(title.message().contains("学习目标为空"));
            assertTrue(title.fixHint().contains("学习目标"));

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> validator.validateOrThrow(candidate));
            assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
            assertTrue(ex.getMessage().contains("TITLE_AND_OBJECTIVES"));
        }

        LessonCandidateDTO one = TestLessons.candidateWithBlocksAndObjectives(
                TestLessons.validBlocks(), List.of("唯一的一条学习目标"));
        QualityGateItemDTO warn = item(
                validator.validate(one), LessonQualityGateValidator.TITLE_AND_OBJECTIVES);
        assertEquals("WARN", warn.status());
        assertFalse(validator.hasFailure(validator.validate(one)));
    }

    @Test
    void codeBlockWithBlankLanguageFails() {
        CodePayloadDTO validPayload = TestLessons.codeBlock().codePayload();
        for (String language : List.of("", "   ")) {
            CodePayloadDTO blankLanguage = new CodePayloadDTO(
                    language, TestLessons.BASE_CODE, validPayload.suggestedBreakpoints(),
                    validPayload.variants(), validPayload.runCommandHint());
            List<LessonBlockDTO> blocks = TestLessons.replaceBlock(
                    TestLessons.validBlocks(), 2, TestLessons.codeBlockWithPayload(blankLanguage));

            LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(blocks);
            QualityGateItemDTO code = item(
                    validator.validate(candidate), LessonQualityGateValidator.CODE_AND_BREAKPOINT_VALID);
            assertEquals("FAIL", code.status());
            assertTrue(code.message().contains("language"));
            assertTrue(code.fixHint().contains("language"));

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> validator.validateOrThrow(candidate));
            assertEquals(ErrorCode.BAD_REQUEST, ex.getErrorCode());
            assertTrue(ex.getMessage().contains("CODE_AND_BREAKPOINT_VALID"));
        }
    }

    @Test
    void duplicateExerciseOptionKeysAreRejected() {
        ExercisePayloadDTO duplicateKeys = new ExercisePayloadDTO(
                "1 + 1 = ?",
                List.of(new ExerciseOptionDTO("A", "2"), new ExerciseOptionDTO("A", "3")),
                "A", "1 + 1 等于 2。", "先计算");
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(TestLessons.replaceBlock(
                TestLessons.validBlocks(), 3, TestLessons.exerciseBlockWithPayload(duplicateKeys)));

        QualityGateItemDTO exercise = item(
                validator.validate(candidate), LessonQualityGateValidator.EXERCISE_COMPLETE);
        assertEquals("FAIL", exercise.status());
        assertTrue(exercise.message().contains("重复"));
        assertTrue(exercise.message().contains("\"A\""));
        assertTrue(exercise.fixHint().contains("唯一"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateOrThrow(candidate));
        assertTrue(ex.getMessage().contains("EXERCISE_COMPLETE"));
    }

    @Test
    void blankExerciseOptionKeyAndTextAreRejected() {
        ExercisePayloadDTO blankKey = new ExercisePayloadDTO(
                "题目",
                List.of(new ExerciseOptionDTO("  ", "2"), new ExerciseOptionDTO("B", "3")),
                "B", "解析", "提示");
        QualityGateItemDTO keyItem = item(
                validator.validate(TestLessons.candidateWithBlocks(TestLessons.replaceBlock(
                        TestLessons.validBlocks(), 3, TestLessons.exerciseBlockWithPayload(blankKey)))),
                LessonQualityGateValidator.EXERCISE_COMPLETE);
        assertEquals("FAIL", keyItem.status());
        assertTrue(keyItem.message().contains("缺少 key"));
        assertTrue(keyItem.fixHint().contains("非空 key"));

        ExercisePayloadDTO blankText = new ExercisePayloadDTO(
                "题目",
                List.of(new ExerciseOptionDTO("A", "  "), new ExerciseOptionDTO("B", "3")),
                "B", "解析", "提示");
        QualityGateItemDTO textItem = item(
                validator.validate(TestLessons.candidateWithBlocks(TestLessons.replaceBlock(
                        TestLessons.validBlocks(), 3, TestLessons.exerciseBlockWithPayload(blankText)))),
                LessonQualityGateValidator.EXERCISE_COMPLETE);
        assertEquals("FAIL", textItem.status());
        assertTrue(textItem.message().contains("缺少 text"));
        assertTrue(textItem.fixHint().contains("非空 text"));
    }

    @Test
    void wellFormedSingleChoiceExercisePasses() {
        ExercisePayloadDTO singleChoice = new ExercisePayloadDTO(
                "1 + 1 = ?",
                List.of(new ExerciseOptionDTO("A", "2"), new ExerciseOptionDTO("B", "3")),
                "A", "1 + 1 等于 2。", "先计算");
        LessonCandidateDTO candidate = TestLessons.candidateWithBlocks(TestLessons.replaceBlock(
                TestLessons.validBlocks(), 3, TestLessons.exerciseBlockWithPayload(singleChoice)));

        List<QualityGateItemDTO> items = validator.validate(candidate);
        assertEquals("PASS", item(items, LessonQualityGateValidator.EXERCISE_COMPLETE).status());
        assertFalse(validator.hasFailure(items));
    }
}
