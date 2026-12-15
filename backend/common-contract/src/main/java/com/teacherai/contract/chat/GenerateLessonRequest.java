package com.teacherai.contract.chat;

/** 触发课时生成请求（可选携带微调后的意图快照覆盖）。 */
public record GenerateLessonRequest(
        IntentSnapshotDTO snapshotOverride
) {}
