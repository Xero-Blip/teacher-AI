package com.teacherai.contract.lesson;

import java.util.List;

/** 代码块的源码、推荐断点、变体实验与运行命令负载。 */
public record CodePayloadDTO(
        String language,
        String sourceCode,
        List<Integer> suggestedBreakpoints,
        List<CodeVariantDTO> variants,
        String runCommandHint
) {
    public CodePayloadDTO(String language, String sourceCode) {
        this(language, sourceCode, null, null, null);
    }
}
