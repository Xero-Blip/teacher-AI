package com.teacherai.block3.mock;

import com.teacherai.contract.chat.ChatReplyDTO;
import com.teacherai.contract.chat.GenerateLessonRequest;
import com.teacherai.contract.chat.GenerateLessonResponse;
import com.teacherai.contract.chat.IntentSnapshotDTO;
import com.teacherai.contract.chat.SendMessageRequest;
import com.teacherai.contract.chat.SessionDTO;
import com.teacherai.contract.chat.SessionMessagesResponse;
import com.teacherai.contract.common.ApiResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 区块 3 Mock REST 控制器（薄入口层）：仅负责路由映射，具体会话状态机与四阶段异步编排
 * 分别由 {@link MockChatSessionService} 与 {@link MockLessonOrchestrator} 承载。
 */
@RestController
@RequestMapping("/api")
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "true", matchIfMissing = true)
public class MockChatOrchestrationController {

    private final MockChatSessionService chatSessionService;

    public MockChatOrchestrationController(MockChatSessionService chatSessionService) {
        this.chatSessionService = chatSessionService;
    }

    @PostMapping("/projects/{projectId}/sessions")
    public ApiResponse<SessionDTO> createSession(@PathVariable String projectId) {
        return ApiResponse.ok(chatSessionService.createSession(projectId));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public ApiResponse<SessionMessagesResponse> getMessages(@PathVariable String sessionId) {
        return ApiResponse.ok(chatSessionService.getMessages(sessionId));
    }

    @PostMapping("/sessions/{sessionId}/messages")
    public ApiResponse<ChatReplyDTO> sendMessage(@PathVariable String sessionId,
                                                 @RequestBody SendMessageRequest req) {
        return ApiResponse.ok(chatSessionService.sendMessage(sessionId, req));
    }

    @GetMapping("/sessions/{sessionId}/intent")
    public ApiResponse<IntentSnapshotDTO> getIntent(@PathVariable String sessionId) {
        return ApiResponse.ok(chatSessionService.getIntent(sessionId));
    }

    @PostMapping("/sessions/{sessionId}/generate")
    public ApiResponse<GenerateLessonResponse> generateLesson(
            @PathVariable String sessionId,
            @RequestBody(required = false) GenerateLessonRequest req) {
        return ApiResponse.ok(chatSessionService.startGeneration(sessionId, req));
    }
}
