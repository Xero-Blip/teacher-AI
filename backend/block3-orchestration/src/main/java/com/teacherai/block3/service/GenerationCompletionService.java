package com.teacherai.block3.service;

import com.teacherai.block3.entity.ChatSessionEntity;
import com.teacherai.block3.repository.ChatIntentSnapshotRepository;
import com.teacherai.block3.repository.ChatSessionRepository;
import com.teacherai.block3.state.SessionStateMachine;
import com.teacherai.contract.chat.IntentSnapshotDTO;
import com.teacherai.contract.chat.SessionStatus;
import com.teacherai.contract.lesson.VersionCommitResultDTO;
import com.teacherai.contract.task.TaskEventPublisher;
import com.teacherai.contract.task.TaskStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生成收尾的归属校验与在线补偿。
 *
 * <p>每次生成启动时把当前快照 ID 写入 {@code chat_session.active_snapshot_id}。迟到的旧任务
 * 在持有会话行锁后必须核对这个 ID，确认自己仍是当前一代任务才能推进状态，防止把新任务 B
 * 误标成 COMPLETED。</p>
 *
 * <p>版本提交后若快照回填/会话收尾暂时失败，会把已提交版本保留在内存 pending 表中，
 * 定时调度、读取消息、读取意图或再次确认生成时都会重试原版本收尾，无需重启即可恢复，也不会重复
 * 提交课时版本。</p>
 */
@Service
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "false", matchIfMissing = false)
public class GenerationCompletionService {

    private static final Logger log = LoggerFactory.getLogger(GenerationCompletionService.class);

    private final ChatSessionRepository sessionRepository;
    private final ChatIntentSnapshotRepository snapshotRepository;
    private final SnapshotResultAttacher resultAttacher;
    private final TaskEventPublisher taskEventPublisher;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;
    // 同一会话可能有多个迟到的通知，按 taskId 隔离，避免相互覆盖。
    private final Map<String, PendingCompletion> pending = new LinkedHashMap<>();
    private final ConcurrentHashMap<String, LessonOrchestrator.GenerationJob> rollbacks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, FailureNotice> failures = new ConcurrentHashMap<>();

    public GenerationCompletionService(ChatSessionRepository sessionRepository,
                                       ChatIntentSnapshotRepository snapshotRepository,
                                       SnapshotResultAttacher resultAttacher,
                                       TaskEventPublisher taskEventPublisher,
                                       ObjectMapper objectMapper,
                                       PlatformTransactionManager transactionManager) {
        this.sessionRepository = sessionRepository;
        this.snapshotRepository = snapshotRepository;
        this.resultAttacher = resultAttacher;
        this.taskEventPublisher = taskEventPublisher;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 先把快照结果版本幂等回填，再对会话行加锁核对“当前是否仍是这个任务”。
     * 迟到的旧任务若发现会话已属于新的快照，只作为旧任务成功结束，不修改新任务的状态。
     */
    public void completeSession(LessonOrchestrator.GenerationJob job, String versionId) {
        completeSession(job.sessionId(), job.snapshotId(), versionId);
    }

    private void completeSession(String sessionId, String snapshotId, String versionId) {
        Boolean attached = transactionTemplate.execute(status ->
                resultAttacher.attachIfAbsent(snapshotId, versionId)
        );
        if (!Boolean.TRUE.equals(attached)) {
            throw new IllegalStateException("意图快照不存在或已回填其他版本: " + snapshotId);
        }

        transactionTemplate.executeWithoutResult(status -> {
            ChatSessionEntity session = sessionRepository.findByIdForUpdate(sessionId)
                    .orElseThrow(() -> new IllegalStateException("备课会话不存在: " + sessionId));
            if (session.getStatus() != SessionStatus.GENERATING
                    || !isCurrentGeneration(session, snapshotId)) {
                return;
            }
            SessionStatus next = SessionStateMachine.afterGenerationSucceeded(session.getStatus());
            session.setStatus(next);
            session.setActiveSnapshotId(null);
            session.setUpdatedAt(Instant.now());
            sessionRepository.save(session);
        });
    }

    /**
     * 生成失败时只回滚仍属于当前任务的那一代会话；迟到的旧任务不能把新任务打回 READY。
     */
    public void rollbackSession(LessonOrchestrator.GenerationJob job) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                ChatSessionEntity session = sessionRepository.findByIdForUpdate(job.sessionId()).orElse(null);
                if (session == null || session.getStatus() != SessionStatus.GENERATING
                        || !isCurrentGeneration(session, job.snapshotId())) {
                    return;
                }
                boolean intentComplete;
                try {
                    intentComplete = IntentRules.withMissingFields(objectMapper.readValue(
                            session.getActiveIntentJson(), IntentSnapshotDTO.class
                    )).missingFields().isEmpty();
                } catch (RuntimeException malformedIntent) {
                    intentComplete = false;
                }
                session.setStatus(SessionStateMachine.afterGenerationFailed(
                        session.getStatus(), intentComplete
                ));
                session.setActiveSnapshotId(null);
                session.setUpdatedAt(Instant.now());
                sessionRepository.save(session);
            });
            rollbacks.remove(job.taskId(), job);
        } catch (RuntimeException rollbackFailure) {
            rollbacks.put(job.taskId(), job);
            log.error("Block3 任务 {} 回滚会话 {} 失败", job.taskId(), job.sessionId(), rollbackFailure);
        }
    }

    /**
     * 记录已经成功提交到区块 4、但仍缺少快照回填/会话收尾的版本。
     */
    public synchronized void registerPending(LessonOrchestrator.GenerationJob job,
                                             VersionCommitResultDTO commit,
                                             Map<String, Object> successPayload) {
        pending.put(job.taskId(), new PendingCompletion(job.sessionId(), job.taskId(), job.snapshotId(),
                commit.versionId(), "课时 v" + commit.versionNo() + " 已生成完毕，可前往预览区查看",
                new LinkedHashMap<>(successPayload), false));
    }

    public synchronized void publishSuccess(String sessionId, String taskId, String snapshotId,
                                            String versionId, String message, Map<String, Object> payload) {
        PendingCompletion notice = new PendingCompletion(sessionId, taskId, snapshotId, versionId, message,
                new LinkedHashMap<>(payload), true);
        pending.put(taskId, notice);
        notifySuccess(notice);
    }

    private boolean notifySuccess(PendingCompletion notice) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>(notice.successPayload());
            payload.put("sessionFinalized", true);
            taskEventPublisher.updateProgress(notice.taskId(), TaskStatus.SUCCEEDED, 100, notice.message(), payload);
            pending.remove(notice.taskId(), notice);
            return true;
        } catch (RuntimeException failure) {
            log.warn("Block3 任务 {} 成功通知待重试", notice.taskId(), failure);
            return false;
        }
    }

    public void publishFailure(String sessionId, String taskId, int progress, String message,
                               Map<String, Object> payload) {
        FailureNotice notice = new FailureNotice(sessionId, taskId, progress, message, payload);
        try {
            taskEventPublisher.updateProgress(taskId, TaskStatus.FAILED, progress, message, payload);
            failures.remove(taskId, notice);
        } catch (RuntimeException failure) {
            failures.put(taskId, notice);
            log.warn("Block3 任务 {} 失败通知待重试", taskId, failure);
        }
    }

    public synchronized Optional<PendingCompletion> pendingFor(String sessionId) {
        return pending.values().stream().filter(n -> sessionId.equals(n.sessionId())).findFirst();
    }

    // 应用已启用 Spring 调度。无人刷新会话时也能继续补偿，读取和确认仍可立即触发。
    @Scheduled(initialDelay = 30000, fixedDelay = 30000)
    public void retryOutstanding() {
        var sessions = new LinkedHashSet<String>();
        synchronized (this) {
            pending.values().forEach(n -> sessions.add(n.sessionId()));
        }
        rollbacks.values().forEach(job -> sessions.add(job.sessionId()));
        failures.values().forEach(n -> sessions.add(n.sessionId()));
        sessions.forEach(this::retryPending);
    }

    /**
     * 在线补偿单个会话的已提交版本。成功时发布迟到的 SUCCEEDED 事件并返回原任务信息，
     * 供 startGeneration 直接把原 taskId/snapshotId 返回，而不是再次提交新版本。
     */
    public synchronized RetryOutcome retryPending(String sessionId) {
        rollbacks.values().stream().filter(job -> sessionId.equals(job.sessionId()))
                .forEach(this::rollbackSession);
        failures.values().stream().filter(n -> sessionId.equals(n.sessionId()))
                .forEach(n -> publishFailure(sessionId, n.taskId(), n.progress(), n.message(), n.payload()));
        PendingCompletion last = null;
        boolean waiting = false;
        for (var notice : pending.values().stream().filter(n -> sessionId.equals(n.sessionId())).toList()) {
            if (!retryCompletion(notice)) {
                waiting = true;
            }
            last = notice;
        }
        return new RetryOutcome(last, last != null && !waiting, waiting);
    }

    private boolean retryCompletion(PendingCompletion current) {
        String sessionId = current.sessionId();
        if (!current.finalized()) {
            try {
                completeSession(sessionId, current.snapshotId(), current.versionId());
            } catch (RuntimeException failure) {
                log.warn("Block3 会话 {} 的版本 {} 待收尾", sessionId, current.versionId(), failure);
                return false;
            }
            PendingCompletion finalized = new PendingCompletion(sessionId, current.taskId(), current.snapshotId(),
                    current.versionId(), current.message(), current.successPayload(), true);
            pending.put(current.taskId(), finalized);
            current = finalized;
        }
        return notifySuccess(current);
    }

    private boolean isCurrentGeneration(ChatSessionEntity session, String snapshotId) {
        String active = session.getActiveSnapshotId();
        if (active != null) {
            return Objects.equals(active, snapshotId);
        }
        // 兼容升级前没有 active_snapshot_id 的旧 GENERATING 行：只有在“最新快照就是它”时才认定它仍是当前任务。
        return snapshotRepository.findCurrent(session)
                .map(latest -> Objects.equals(snapshotId, latest.getSnapshotId()))
                .orElse(false);
    }

    private record FailureNotice(String sessionId, String taskId, int progress, String message,
                                 Map<String, Object> payload) {}

    public record PendingCompletion(String sessionId, String taskId, String snapshotId, String versionId, String message,
                                    Map<String, Object> successPayload, boolean finalized) {}

    public record RetryOutcome(PendingCompletion pending,
                               boolean recovered,
                               boolean stillPending) {
    }
}
