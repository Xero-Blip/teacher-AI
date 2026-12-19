package com.teacherai.block3.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 单实例内按会话串行化意图变更、生成启动与异步收尾，避免状态与消息的读写竞态。
 *
 * <p>该锁消除同一实例内“先检查再写入”的窗口；生成启动事务还会对 chat_session 行加
 * {@code SELECT ... FOR UPDATE} 并重新检查状态，因此多实例同时确认时也只有一个请求能
 * 创建任务与快照。意图编辑与生成收尾的串行化仍是单实例级保护。</p>
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "false", matchIfMissing = false)
public class SessionLockRegistry {

    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public ReentrantLock forSession(String sessionId) {
        return locks.computeIfAbsent(String.valueOf(sessionId), ignored -> new ReentrantLock());
    }
}
