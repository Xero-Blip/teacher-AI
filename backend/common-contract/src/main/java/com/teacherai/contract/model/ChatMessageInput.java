package com.teacherai.contract.model;

/** 大模型对话单条角色消息入参。 */
public record ChatMessageInput(
        String role,
        String content
) {}
