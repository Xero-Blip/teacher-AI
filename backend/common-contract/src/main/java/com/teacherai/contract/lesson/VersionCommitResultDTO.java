package com.teacherai.contract.lesson;

import java.time.Instant;

/** 新版本提交结果（新版本号、父版本与 HTML 预览地址）。 */
public record VersionCommitResultDTO(
        String versionId,
        String lessonId,
        int versionNo,
        String parentVersionId,
        String previewUrl,
        String commitNote,
        Instant createdAt
) {}
