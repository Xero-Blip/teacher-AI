package com.teacherai.contract.lesson;

import jakarta.validation.constraints.NotNull;

/** 发起课时导出请求（目标格式）。 */
public record LessonExportRequest(
        @NotNull(message = "导出格式 format 不能为空")
        ExportFormat format
) {}
