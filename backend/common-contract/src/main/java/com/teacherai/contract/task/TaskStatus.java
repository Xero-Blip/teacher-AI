package com.teacherai.contract.task;

/** 异步任务状态机枚举（排队 / 运行中 / 成功 / 失败）。 */
public enum TaskStatus {
    PENDING,
    RUNNING,
    SUCCEEDED,
    FAILED
}
