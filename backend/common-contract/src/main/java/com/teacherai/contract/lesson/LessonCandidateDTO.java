package com.teacherai.contract.lesson;

import java.util.List;

/** 区块 3 生成并提交区块 4 校验的候选课时草稿 DTO。 */
public record LessonCandidateDTO(
        String title,
        List<String> learningObjectives,
        String targetAudience,
        Integer durationMinutes,
        List<LessonBlockDTO> blocks
) {}
