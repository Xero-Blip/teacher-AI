package com.teacherai.contract.sandbox;

import java.util.List;

/** 统一调试控制指令请求（指令类型与断点行号）。 */
public record DebugCommandRequest(
        DebugCommandType command,   // SET_BREAKPOINT, RUN, STEP, CONTINUE, STOP
        List<Integer> breakpoints   // 1-based 行号列表（仅 SET_BREAKPOINT 时必填）
) {}
