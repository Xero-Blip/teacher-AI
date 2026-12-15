package com.teacherai.contract.common;

import java.util.UUID;

/** 跨模块统一短 ID 生成器（消除各区块重复的 UUID 截断样板）。 */
public final class IdGenerator {

    private IdGenerator() {
    }

    /** 生成指定长度的无连字符随机十六进制短串（1~32 位）。 */
    public static String shortUuid(int length) {
        return UUID.randomUUID().toString().replace("-", "").substring(0, Math.clamp(length, 1, 32));
    }

    /** 生成带业务前缀的短 ID（如 {@code proj-xxxx} / {@code task-xxxx}）。 */
    public static String prefixed(String prefix, int length) {
        return prefix + shortUuid(length);
    }
}
