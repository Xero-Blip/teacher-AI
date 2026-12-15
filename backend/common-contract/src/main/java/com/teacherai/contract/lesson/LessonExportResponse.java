package com.teacherai.contract.lesson;

/** 发起课时导出响应（导出 ID、任务 ID 与下载地址）。 */
public record LessonExportResponse(
        String exportId,
        String taskId,
        String status,
        String downloadUrl
) {}
