package com.teacherai.block3.service;

import com.teacherai.block3.repository.ChatIntentSnapshotRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 幂等地把已提交版本号挂到意图快照上。调用方负责事务边界，因此回填失败时可以整体回滚。
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "false", matchIfMissing = false)
public class SnapshotResultAttacher {

    private final ChatIntentSnapshotRepository snapshotRepository;

    public SnapshotResultAttacher(ChatIntentSnapshotRepository snapshotRepository) {
        this.snapshotRepository = snapshotRepository;
    }

    /**
     * @return true 表示本次成功回填，或快照已绑定同一个版本；false 表示快照不存在或绑定了其他版本
     */
    public boolean attachIfAbsent(String snapshotId, String versionId) {
        int changed = snapshotRepository.attachResultVersion(snapshotId, versionId);
        if (changed == 1) {
            return true;
        }
        var existing = snapshotRepository.findById(snapshotId).orElse(null);
        return existing != null && versionId.equals(existing.getResultVersionId());
    }
}
