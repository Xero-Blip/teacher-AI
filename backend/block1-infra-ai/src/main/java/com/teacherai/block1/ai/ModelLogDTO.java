package com.teacherai.block1.ai;

import java.time.Instant;

/**
 * 大模型调用审计日志对外展示 DTO（隔离持久化实体 {@link SysModelLogEntity}）。
 */
public record ModelLogDTO(
        Long id,
        String projectId,
        String scene,
        String modelName,
        long latencyMs,
        int promptTokens,
        String status,
        String errorMsg,
        Instant createdAt
) {
    public static ModelLogDTO from(SysModelLogEntity entity) {
        return new ModelLogDTO(
                entity.getId(),
                entity.getProjectId(),
                entity.getScene(),
                entity.getModelName(),
                entity.getLatencyMs(),
                entity.getPromptTokens(),
                entity.getStatus(),
                entity.getErrorMsg(),
                entity.getCreatedAt()
        );
    }
}
