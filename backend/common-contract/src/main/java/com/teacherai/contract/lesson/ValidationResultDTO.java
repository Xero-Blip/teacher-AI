package com.teacherai.contract.lesson;

import java.util.List;

/** 候选课时规则校验结果（通过标志与错误明细）。 */
public record ValidationResultDTO(
        boolean valid,
        List<String> errors
) {
    public static ValidationResultDTO ok() {
        return new ValidationResultDTO(true, List.of());
    }

    public static ValidationResultDTO fail(List<String> errors) {
        return new ValidationResultDTO(false, errors);
    }
}
