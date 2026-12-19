package com.teacherai.block3.service;

import com.teacherai.contract.knowledge.EvidenceChunkDTO;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LessonCandidateValidatorTest {

    private final LessonCandidateValidator validator = new LessonCandidateValidator();

    private static final EvidenceChunkDTO EVIDENCE = new EvidenceChunkDTO(
            "chunk-1", "mat-1", "讲义.pdf", 0, "二叉树先序遍历", "P.12", 0.9
    );

    @Test
    void acceptsKnowledgeCitationsFromCurrentRetrieval() {
        assertThat(validator.citationErrors(candidate(List.of("chunk-1")), List.of(EVIDENCE))).isEmpty();
    }

    @Test
    void rejectsKnowledgeBlockWithoutCitationWhenEvidenceExists() {
        assertThat(validator.citationErrors(candidate(List.of()), List.of(EVIDENCE)))
                .anyMatch(error -> error.contains("未标注引用来源"));
    }

    @Test
    void rejectsCitationNotReturnedByRetrieval() {
        assertThat(validator.citationErrors(candidate(List.of("chunk-ghost")), List.of(EVIDENCE)))
                .anyMatch(error -> error.contains("chunk-ghost"));
    }

    @Test
    void rejectsFabricatedCitationWhenNoEvidenceWasReturned() {
        assertThat(validator.citationErrors(candidate(List.of("chunk-ghost")), List.of()))
                .anyMatch(error -> error.contains("检索未命中") && error.contains("chunk-ghost"));
    }

    @Test
    void acceptsEmptyCitationsWhenNoEvidenceWasReturned() {
        assertThat(validator.citationErrors(candidate(List.of()), List.of())).isEmpty();
    }

    private LessonCandidateDTO candidate(List<String> citations) {
        List<LessonBlockDTO> blocks = List.of(
                new LessonBlockDTO("blk_intro_01", BlockType.INTRO, "导入", "导入正文", null, List.of()),
                new LessonBlockDTO("blk_kp_01", BlockType.KNOWLEDGE, "核心知识", "知识正文", null, citations),
                new LessonBlockDTO("blk_summary_01", BlockType.SUMMARY, "总结", "总结正文", null, List.of())
        );
        return new LessonCandidateDTO("二叉树", List.of("目标一", "目标二"), "大二", 45, blocks);
    }
}
