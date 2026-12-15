package com.teacherai.contract.chat;

/** 触发课时生成响应（返回异步任务 ID 与冻结意图快照 ID）。 */
public record GenerateLessonResponse(
        String taskId,
        String snapshotId
) {}
