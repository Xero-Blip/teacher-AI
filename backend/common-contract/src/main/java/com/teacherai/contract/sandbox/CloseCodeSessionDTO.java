package com.teacherai.contract.sandbox;

/** 关闭代码调试会话响应（关闭与资源回收状态）。 */
public record CloseCodeSessionDTO(
        boolean closed,
        boolean recycled
) {}
