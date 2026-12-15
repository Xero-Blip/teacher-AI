package com.teacherai.contract.model;

/** 视频关键帧时间戳、画面摘要与 OCR 文本 DTO。 */
public record FrameSummaryDTO(
        String timestampLabel,
        String summary,
        String ocrText
) {}
