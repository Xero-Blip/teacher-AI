package com.teacherai.contract.task;

import java.time.Instant;

/** 通过 SSE 广播的异步任务实时进度事件 DTO。 */
public record TaskUpdateEventDTO(
        String taskId,
        String projectId,
        TaskType taskType,
        TaskStatus status,
        int progress,
        String message,
        Object payload,
        Instant timestamp
) {}
