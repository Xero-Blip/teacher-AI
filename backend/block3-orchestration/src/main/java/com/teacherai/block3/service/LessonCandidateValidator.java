package com.teacherai.block3.service;

import com.teacherai.contract.knowledge.EvidenceChunkDTO;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 区块 3 自身的引用核验：只能引用本次检索返回的 chunkId，且证据存在时必须非空。
 *
 * <p>该检查不依赖区块 4 的实现，避免“结构合法但编造引用”的候选课时进入落库阶段。</p>
 */
@Component
@ConditionalOnProperty(name = "teacherai.mock.block3-chat", havingValue = "false", matchIfMissing = false)
public class LessonCandidateValidator {

    public List<String> citationErrors(LessonCandidateDTO candidate, List<EvidenceChunkDTO> evidence) {
        if (candidate == null) {
            return List.of("候选课时为空，无法核验引用");
        }
        Set<String> errors = new LinkedHashSet<>();
        List<LessonBlockDTO> blocks = candidate.blocks() == null ? List.of() : candidate.blocks();
        if (blocks.isEmpty()) {
            errors.add("候选课时不包含任何内容块，无法核验 chunkId 引用");
            return List.copyOf(errors);
        }

        Map<String, EvidenceChunkDTO> whitelist = new LinkedHashMap<>();
        if (evidence != null) {
            for (EvidenceChunkDTO chunk : evidence) {
                if (chunk != null && chunk.chunkId() != null && !chunk.chunkId().isBlank()) {
                    whitelist.putIfAbsent(chunk.chunkId(), chunk);
                }
            }
        }

        boolean hasAnyCitation = false;
        for (int i = 0; i < blocks.size(); i++) {
            LessonBlockDTO block = blocks.get(i);
            if (block == null) {
                continue;
            }
            String label = blockLabel(block, i);
            List<String> cited = block.citedChunkIds() == null ? List.of() : block.citedChunkIds();
            List<String> nonBlankCited = cited.stream()
                    .filter(id -> id != null && !id.isBlank())
                    .map(String::trim)
                    .toList();
            if (!nonBlankCited.isEmpty()) {
                hasAnyCitation = true;
            }

            if (whitelist.isEmpty()) {
                if (!nonBlankCited.isEmpty()) {
                    errors.add(label + " 在检索未命中任何资料证据时引用了不存在的 chunkId: "
                            + String.join(", ", nonBlankCited));
                }
                continue;
            }

            if (block.blockType() == BlockType.KNOWLEDGE && nonBlankCited.isEmpty()) {
                errors.add("知识点块 " + label + " 未标注引用来源 chunkIds");
            }
            if (cited.size() != nonBlankCited.size()) {
                errors.add(label + " 的 citedChunkIds 包含空值");
            }
            for (String chunkId : nonBlankCited) {
                if (!whitelist.containsKey(chunkId)) {
                    errors.add(label + " 引用了本次检索未返回的 chunkId: " + chunkId);
                }
            }
        }

        if (!whitelist.isEmpty() && !hasAnyCitation) {
            errors.add("本次检索命中了资料证据，但候选课时未在任何块中标注 chunkIds");
        }
        return List.copyOf(errors);
    }

    private String blockLabel(LessonBlockDTO block, int index) {
        String blockId = block.blockId();
        return blockId == null || blockId.isBlank() ? "第 " + (index + 1) + " 个块" : blockId;
    }
}
