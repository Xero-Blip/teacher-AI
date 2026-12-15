package com.teacherai.contract.chat;

/** 备课会话状态机枚举（收集中 / 待生成 / 生成中 / 已完成）。 */
public enum SessionStatus {
    COLLECTING,
    READY_TO_GENERATE,
    GENERATING,
    COMPLETED
}
