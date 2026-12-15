package com.teacherai.contract.sandbox;

/** 调试控制指令受理回执 DTO。 */
public record DebugCommandAckDTO(
        boolean accepted,
        String sessionStatus
) {}
