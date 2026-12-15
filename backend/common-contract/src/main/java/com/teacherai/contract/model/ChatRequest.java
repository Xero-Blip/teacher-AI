package com.teacherai.contract.model;

import java.util.List;

/** 统一大模型多轮对话请求 DTO。 */
public record ChatRequest(
        String projectId,
        String scene,
        String systemPrompt,
        List<ChatMessageInput> messages,
        Double temperature,
        Integer maxTokens,
        String model
) {
    public static ChatRequest of(String projectId, String scene, String systemPrompt, List<ChatMessageInput> messages) {
        return new ChatRequest(projectId, scene, systemPrompt, messages, 0.3, 2048, null);
    }
}
