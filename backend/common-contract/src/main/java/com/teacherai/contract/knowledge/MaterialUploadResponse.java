package com.teacherai.contract.knowledge;

/** 资料上传秒回响应（资料 ID、异步任务 ID 与初始状态）。 */
public record MaterialUploadResponse(
        String materialId,
        String taskId,
        MaterialStatus status
) {}
