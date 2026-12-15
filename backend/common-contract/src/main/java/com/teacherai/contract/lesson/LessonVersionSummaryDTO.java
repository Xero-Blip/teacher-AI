package com.teacherai.contract.lesson;

import java.time.Instant;

/** 课时历史版本列表摘要 DTO。 */
public record LessonVersionSummaryDTO(
        String versionId,
        String projectId,
        String lessonId,
        int versionNo,
        String parentVersionId,
        String title,
        String commitNote,
        String previewUrl,
        Instant createdAt
) {}
