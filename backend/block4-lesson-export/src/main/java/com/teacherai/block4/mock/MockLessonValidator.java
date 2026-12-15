package com.teacherai.block4.mock;

import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.ValidationResultDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 区块 4 Mock 候选课时结构校验器（独立承担规则校验，便于区块 3 自动修复闭环展示）。
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block4-lesson", havingValue = "true", matchIfMissing = true)
public class MockLessonValidator {

    public ValidationResultDTO validate(LessonCandidateDTO candidate) {
        List<String> errors = new ArrayList<>();
        if (candidate == null) {
            return ValidationResultDTO.fail(List.of("candidate 不能为空"));
        }
        if (candidate.title() == null || candidate.title().isBlank()) {
            errors.add("课时标题不能为空");
        }
        if (candidate.blocks() == null || candidate.blocks().isEmpty()) {
            errors.add("课时内容块列表不能为空");
        } else {
            Set<String> ids = new HashSet<>();
            boolean hasKnowledge = false;
            for (LessonBlockDTO block : candidate.blocks()) {
                if (block.blockId() == null || block.blockId().isBlank()) {
                    errors.add("存在空的 blockId");
                } else if (!ids.add(block.blockId())) {
                    errors.add("重复的 blockId: " + block.blockId());
                }
                if (block.blockType() == BlockType.KNOWLEDGE) {
                    hasKnowledge = true;
                }
                if (block.blockType() == BlockType.CODE && (block.codePayload() == null
                        || block.codePayload().sourceCode() == null || block.codePayload().sourceCode().isBlank())) {
                    errors.add("CODE 块缺少源码: " + block.blockId());
                }
            }
            if (!hasKnowledge) {
                errors.add("至少需要包含一个 KNOWLEDGE 知识点块");
            }
        }
        return errors.isEmpty() ? ValidationResultDTO.ok() : ValidationResultDTO.fail(errors);
    }
}
