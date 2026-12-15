package com.teacherai.contract.model;

/** 音频转写单条时间片段 DTO（起止秒与文本）。 */
public record TranscriptSegmentDTO(
        double startSec,
        double endSec,
        String text
) {}
