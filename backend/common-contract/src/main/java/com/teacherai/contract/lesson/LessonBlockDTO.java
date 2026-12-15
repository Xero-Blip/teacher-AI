package com.teacherai.contract.lesson;

import java.util.List;

/** 跨版本稳定的课时内容块 DTO（含正文、代码、习题、术语与引用）。 */
public record LessonBlockDTO(
        String blockId,
        BlockType blockType,
        String title,
        String markdownContent,
        CodePayloadDTO codePayload,
        List<String> citedChunkIds,
        String sectionLabel,
        String calloutType,
        ExercisePayloadDTO exercisePayload,
        List<TermGlossDTO> terms
) {
    public LessonBlockDTO(String blockId, BlockType blockType, String title,
                          String markdownContent, CodePayloadDTO codePayload, List<String> citedChunkIds) {
        this(blockId, blockType, title, markdownContent, codePayload, citedChunkIds, null, null, null, null);
    }
}
