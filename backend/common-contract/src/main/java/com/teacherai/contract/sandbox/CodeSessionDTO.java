package com.teacherai.contract.sandbox;

import java.util.List;

/** 代码调试会话元信息与运行时能力清单 DTO。 */
public record CodeSessionDTO(
        String sessionId,
        String versionId,
        String codeBlockId,
        String language,
        String sourceCode,
        List<String> capabilities,
        String status
) {}
