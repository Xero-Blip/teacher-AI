package com.teacherai.contract.sandbox;

/** 调试控制指令枚举（设断点 / 运行 / 单步 / 继续 / 停止）。 */
public enum DebugCommandType {
    SET_BREAKPOINT,
    RUN,
    STEP,
    CONTINUE,
    STOP
}
