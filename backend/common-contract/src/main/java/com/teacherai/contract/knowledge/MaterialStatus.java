package com.teacherai.contract.knowledge;

/** 资料解析状态机枚举（排队 / 解析中 / 就绪 / 失败）。 */
public enum MaterialStatus {
    PENDING,
    PARSING,
    READY,
    FAILED
}
