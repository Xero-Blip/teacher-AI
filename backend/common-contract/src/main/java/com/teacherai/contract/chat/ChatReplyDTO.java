package com.teacherai.contract.chat;

import java.util.List;

/** 单轮备课对话回复（含最新意图、缺项清单与是否可生成标志）。 */
public record ChatReplyDTO(
        String replyText,
        IntentSnapshotDTO intent,
        List<String> missingFields,
        boolean canGenerate,
        SessionStatus sessionStatus
) {}
