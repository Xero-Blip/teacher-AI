package com.teacherai.contract.model;

import java.util.List;

/** 音频转写完整结果（全文、时长、语种与分段列表）。 */
public record TranscriptResultDTO(
        String text,
        double durationSec,
        String language,
        List<TranscriptSegmentDTO> segments
) {}
