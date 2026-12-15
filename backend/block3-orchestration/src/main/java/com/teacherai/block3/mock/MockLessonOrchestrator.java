package com.teacherai.block3.mock;

import com.teacherai.contract.chat.IntentSnapshotDTO;
import com.teacherai.contract.chat.SessionStatus;
import com.teacherai.contract.knowledge.EvidenceChunkDTO;
import com.teacherai.contract.knowledge.KnowledgeRetrievalService;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.LessonVersionService;
import com.teacherai.contract.lesson.ValidationResultDTO;
import com.teacherai.contract.lesson.VersionCommitResultDTO;
import com.teacherai.contract.model.ModelAdapterClient;
import com.teacherai.contract.model.StructuredPrompt;
import com.teacherai.contract.task.TaskEventPublisher;
import com.teacherai.contract.task.TaskStatus;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 区块 3 Mock 四阶段异步教学编排引擎（仅通过 {@code common-contract} 跨模块协作）：
 * <ol>
 *   <li><b>20% 证据检索</b>：调用区块 2 {@link KnowledgeRetrievalService#searchEvidence}；</li>
 *   <li><b>50% 候选生成</b>：调用区块 1 {@link ModelAdapterClient#generateStructured}；</li>
 *   <li><b>75% 校验与引用核验</b>：调用区块 4 {@link LessonVersionService#validateCandidate} 并核验引用切片归属；</li>
 *   <li><b>100% 提交渲染</b>：调用区块 4 {@link LessonVersionService#commitAndRenderHtml} 并经区块 1 SSE 推送完成。</li>
 * </ol>
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "true", matchIfMissing = true)
public class MockLessonOrchestrator {

    private final ModelAdapterClient modelAdapterClient;
    private final KnowledgeRetrievalService knowledgeRetrievalService;
    private final LessonVersionService lessonVersionService;
    private final TaskEventPublisher taskEventPublisher;
    private final ObjectMapper objectMapper;

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "chat-mock-orch");
        thread.setDaemon(true);
        return thread;
    });

    public MockLessonOrchestrator(ModelAdapterClient modelAdapterClient,
                                  KnowledgeRetrievalService knowledgeRetrievalService,
                                  LessonVersionService lessonVersionService,
                                  TaskEventPublisher taskEventPublisher,
                                  ObjectMapper objectMapper) {
        this.modelAdapterClient = modelAdapterClient;
        this.knowledgeRetrievalService = knowledgeRetrievalService;
        this.lessonVersionService = lessonVersionService;
        this.taskEventPublisher = taskEventPublisher;
        this.objectMapper = objectMapper;
    }

    public void submitGeneration(String sessionId,
                                 String projectId,
                                 IntentSnapshotDTO snapshot,
                                 String taskId,
                                 Consumer<SessionStatus> statusUpdater) {
        executor.submit(() -> executePipeline(sessionId, projectId, snapshot, taskId, statusUpdater));
    }

    private void executePipeline(String sessionId,
                                 String projectId,
                                 IntentSnapshotDTO snapshot,
                                 String taskId,
                                 Consumer<SessionStatus> statusUpdater) {
        try {
            // 阶段 1（20%）：绑定资料 RAG 证据检索
            Thread.sleep(350);
            List<EvidenceChunkDTO> chunks = knowledgeRetrievalService.searchEvidence(
                    projectId, snapshot.topic(), snapshot.boundMaterialIds(), 6);
            taskEventPublisher.updateProgress(taskId, TaskStatus.RUNNING, 20,
                    "已完成课件证据检索，命中 " + chunks.size() + " 条带页码证据片段",
                    Map.of("evidenceCount", chunks.size()));

            // 阶段 2（50%）：结构化候选课时生成
            Thread.sleep(450);
            LessonCandidateDTO candidate = modelAdapterClient.generateStructured(
                    StructuredPrompt.of(projectId, "LESSON_GENERATE",
                            "根据教学意图生成课时。证据引用仅使用提供的切片 ID，没有证据时留空。"
                                    + "按 needCodeDemo 决定是否生成代码实验及附属练习。",
                            objectMapper.writeValueAsString(Map.of("intent", snapshot, "evidence", chunks)),
                            "LessonCandidateDTO"),
                    LessonCandidateDTO.class);
            taskEventPublisher.updateProgress(taskId, TaskStatus.RUNNING, 50,
                    "大模型已完成结构化候选课时草稿生成", null);

            // 阶段 3（75%）：结构规则校验与引用白名单核验
            Thread.sleep(400);
            ValidationResultDTO validation = lessonVersionService.validateCandidate(candidate);
            if (!validation.valid()) {
                throw new IllegalStateException("候选课时校验失败: " + String.join("; ", validation.errors()));
            }
            verifyCitedChunksInRetrievedEvidence(candidate, chunks);
            taskEventPublisher.updateProgress(taskId, TaskStatus.RUNNING, 75,
                    "课时结构检查通过，正在提交课时快照并渲染 HTML 预览", null);

            // 阶段 4（100%）：不可变版本提交与 HTML 预览渲染
            Thread.sleep(350);
            VersionCommitResultDTO commit = lessonVersionService.commitAndRenderHtml(
                    projectId, candidate, "由会话 " + sessionId + " 自动编排生成");
            statusUpdater.accept(SessionStatus.COMPLETED);
            taskEventPublisher.updateProgress(taskId, TaskStatus.SUCCEEDED, 100,
                    "课时 v" + commit.versionNo() + " 已生成完毕，可前往预览区查看",
                    Map.of("versionId", commit.versionId(), "versionNo", commit.versionNo(), "previewUrl", commit.previewUrl()));
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            statusUpdater.accept(SessionStatus.READY_TO_GENERATE);
            taskEventPublisher.updateProgress(taskId, TaskStatus.FAILED, 100, "课时编排被中断", null);
        } catch (Exception ex) {
            statusUpdater.accept(SessionStatus.READY_TO_GENERATE);
            taskEventPublisher.updateProgress(taskId, TaskStatus.FAILED, 100,
                    "课时编排失败: " + ex.getMessage(), null);
        }
    }

    private void verifyCitedChunksInRetrievedEvidence(LessonCandidateDTO candidate, List<EvidenceChunkDTO> chunks) {
        Set<String> retrievedIds = chunks.stream().map(EvidenceChunkDTO::chunkId).collect(Collectors.toSet());
        boolean hasUnknownCitation = candidate.blocks().stream().anyMatch(block ->
                block.citedChunkIds() != null && !retrievedIds.containsAll(block.citedChunkIds()));
        if (hasUnknownCitation) {
            throw new IllegalStateException("候选课时包含本次检索未返回的引用");
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
