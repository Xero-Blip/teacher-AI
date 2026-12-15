package com.teacherai.contract.chat;

import java.time.Instant;

/** 多轮备课对话单条消息 DTO。 */
public record ChatMessageDTO(
        Long msgId,
        String sessionId,
        String role,
        String content,
        InputType inputType,
        Instant createdAt
) {}
