package com.teacherai.contract.task;

import java.time.Instant;

/** 异步任务持久化状态查询响应 DTO。 */
public record AsyncTaskDTO(
        String taskId,
        String projectId,
        TaskType taskType,
        TaskStatus status,
        int progress,
        String message,
        Object payload,
        Instant createdAt,
        Instant updatedAt
) {}
