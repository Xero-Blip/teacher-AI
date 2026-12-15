package com.teacherai.block1.task;

import com.teacherai.block1.system.InfraProperties;
import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 线程安全的项目级 SSE 连接池：
 * <ul>
 *   <li>使用 CAS 原子校验并发连接上限，防止高并发下连接数超卖；</li>
 *   <li>使用 {@link ConcurrentHashMap#compute} 保证按 {@code projectId} 增删列表的原子性，消除空列表清理竞态；</li>
 *   <li>每 25 秒自动发送 {@code : ping} 注释心跳防代理断连，客户端断开/超时/异常自动回收连接。</li>
 * </ul>
 */
@Component
public class SseHub {

    private static final Logger log = LoggerFactory.getLogger(SseHub.class);

    private final InfraProperties infraProperties;
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> emittersByProject = new ConcurrentHashMap<>();
    private final AtomicInteger activeCount = new AtomicInteger(0);

    public SseHub(InfraProperties infraProperties) {
        this.infraProperties = infraProperties;
    }

    public SseEmitter subscribe(String projectId) {
        reserveConnectionSlot();

        SseEmitter emitter = new SseEmitter(infraProperties.getSseTimeoutMs());
        emittersByProject.compute(projectId, (key, existing) -> {
            CopyOnWriteArrayList<SseEmitter> list = existing == null ? new CopyOnWriteArrayList<>() : existing;
            list.add(emitter);
            return list;
        });

        Runnable cleanup = () -> removeEmitter(projectId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of(
                            "projectId", projectId,
                            "status", "connected",
                            "timestamp", Instant.now().toString()
                    )));
        } catch (IOException | IllegalStateException ex) {
            cleanup.run();
        }
        return emitter;
    }

    public void broadcast(String projectId, String eventName, Object payload) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByProject.get(projectId);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : List.copyOf(list)) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (IOException | IllegalStateException ex) {
                log.debug("Removing dead SSE emitter for project {}: {}", projectId, ex.getMessage());
                removeEmitter(projectId, emitter);
            }
        }
    }

    /**
     * 每 25 秒发送 SSE 注释心跳（: ping），防止反向代理或浏览器空闲断连。
     */
    @Scheduled(fixedRateString = "${app.infra.sse-heartbeat-interval-ms:25000}")
    public void sendHeartbeat() {
        if (emittersByProject.isEmpty()) {
            return;
        }
        for (Map.Entry<String, CopyOnWriteArrayList<SseEmitter>> entry : emittersByProject.entrySet()) {
            String projectId = entry.getKey();
            for (SseEmitter emitter : List.copyOf(entry.getValue())) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException ex) {
                    removeEmitter(projectId, emitter);
                }
            }
        }
    }

    public int getActiveConnectionCount() {
        return activeCount.get();
    }

    public int getProjectConnectionCount(String projectId) {
        CopyOnWriteArrayList<SseEmitter> list = emittersByProject.get(projectId);
        return list == null ? 0 : list.size();
    }

    private void reserveConnectionSlot() {
        int max = Math.max(1, infraProperties.getSseMaxConnections());
        while (true) {
            int current = activeCount.get();
            if (current >= max) {
                throw new BusinessException(ErrorCode.SANDBOX_CAPACITY_FULL,
                        "SSE 连接数已达到上限 (" + max + ")");
            }
            if (activeCount.compareAndSet(current, current + 1)) {
                return;
            }
        }
    }

    private void removeEmitter(String projectId, SseEmitter emitter) {
        AtomicBoolean removed = new AtomicBoolean(false);
        emittersByProject.computeIfPresent(projectId, (key, list) -> {
            if (list.remove(emitter)) {
                removed.set(true);
            }
            return list.isEmpty() ? null : list;
        });
        if (removed.get()) {
            activeCount.decrementAndGet();
        }
    }

    @PreDestroy
    public void shutdown() {
        emittersByProject.forEach((projectId, list) -> {
            for (SseEmitter emitter : List.copyOf(list)) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                }
            }
        });
        emittersByProject.clear();
        activeCount.set(0);
    }
}
