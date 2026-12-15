package com.teacherai.contract.lesson;

import java.util.List;

/** 单变量对照实验的代码变体定义 DTO。 */
public record CodeVariantDTO(
        String variantId,
        String label,
        String changedSummary,
        String sourceCode,
        List<Integer> modifiedLines,
        String expectedDiffNote
) {
    public CodeVariantDTO {
        modifiedLines = modifiedLines == null ? null : List.copyOf(modifiedLines);
    }
}
