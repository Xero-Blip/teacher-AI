package com.teacherai.contract.chat;

import java.time.Instant;

/** 备课会话基础信息与当前意图快照 DTO。 */
public record SessionDTO(
        String sessionId,
        String projectId,
        SessionStatus status,
        IntentSnapshotDTO activeIntent,
        Instant createdAt,
        Instant updatedAt
) {}
