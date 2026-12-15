package com.teacherai.contract.sandbox;

/** 创建代码调试会话请求（课时代码块定位或自定义源码）。 */
public record CreateCodeSessionRequest(
        String versionId,
        String codeBlockId,
        String customCode,
        String language
) {}
