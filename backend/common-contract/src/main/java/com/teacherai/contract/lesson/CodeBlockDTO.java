package com.teacherai.contract.lesson;

/** 向区块 5 只读暴露的课时代码块 DTO。 */
public record CodeBlockDTO(
        String versionId,
        String blockId,
        String title,
        String language,
        String sourceCode
) {}
