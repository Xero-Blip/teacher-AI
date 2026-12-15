package com.teacherai.contract.lesson;

import java.util.List;

/** 预测自测题题干、选项、答案与解析负载。 */
public record ExercisePayloadDTO(
        String question,
        List<ExerciseOptionDTO> options,
        String correctKey,
        String explanation,
        String triggerHint
) {
    public ExercisePayloadDTO {
        options = options == null ? null : List.copyOf(options);
    }
}
