package com.teacherai.contract.knowledge;

import java.time.Instant;

/** 资料列表摘要信息 DTO。 */
public record MaterialSummaryDTO(
        String materialId,
        String projectId,
        String fileName,
        String fileType,
        String usageTag,
        MaterialStatus status,
        int chunkCount,
        String errorMsg,
        Instant createdAt
) {}
