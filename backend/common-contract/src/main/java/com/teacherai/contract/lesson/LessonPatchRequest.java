package com.teacherai.contract.lesson;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 块级局部修订请求（基准版本 ID、目标块 ID 与修订模式/内容）。 */
public record LessonPatchRequest(
        @NotBlank(message = "baseVersionId 不能为空")
        String baseVersionId,
        @NotBlank(message = "blockId 不能为空")
        String blockId,
        @NotNull(message = "修改模式 mode 不能为空")
        PatchMode mode,
        @NotBlank(message = "修改内容或修改意见不能为空")
        String instructionOrContent
) {}
