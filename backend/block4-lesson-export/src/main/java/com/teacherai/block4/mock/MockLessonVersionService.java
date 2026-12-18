package com.teacherai.block4.mock;

import com.teacherai.block4.render.LessonHtmlRenderer;
import com.teacherai.block4.validator.LessonQualityGateValidator;
import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import com.teacherai.contract.common.IdGenerator;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.CodeBlockDTO;
import com.teacherai.contract.lesson.CodePayloadDTO;
import com.teacherai.contract.lesson.ExportFormat;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.LessonCodeQueryService;
import com.teacherai.contract.lesson.LessonExportResponse;
import com.teacherai.contract.lesson.LessonPatchRequest;
import com.teacherai.contract.lesson.LessonSnapshotDTO;
import com.teacherai.contract.lesson.LessonVersionService;
import com.teacherai.contract.lesson.LessonVersionSummaryDTO;
import com.teacherai.contract.lesson.PatchMode;
import com.teacherai.contract.lesson.QualityGateItemDTO;
import com.teacherai.contract.lesson.TermGlossDTO;
import com.teacherai.contract.lesson.ValidationResultDTO;
import com.teacherai.contract.lesson.VersionCommitResultDTO;
import com.teacherai.contract.task.TaskEventPublisher;
import com.teacherai.contract.task.TaskStatus;
import com.teacherai.contract.task.TaskType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 区块 4 Mock 版本管理与导出核心服务：同时实现 {@link LessonVersionService} 与 {@link LessonCodeQueryService}。
 *
 * <p>核心能力拆分清晰：质量闸门委托 {@link LessonQualityGateValidator}，HTML 渲染委托 {@link LessonHtmlRenderer}，
 * 本类聚焦不可变版本快照（v1 -> v2）、40901 基准版本乐观锁检测、块级无损补丁与导出产物管理。</p>
 */
@Service
@ConditionalOnProperty(name = "teacherai.mock.block4-lesson", havingValue = "true", matchIfMissing = true)
public class MockLessonVersionService implements LessonVersionService, LessonCodeQueryService {

    private final TaskEventPublisher taskEventPublisher;
    private final LessonQualityGateValidator qualityGateValidator;
    private final LessonHtmlRenderer htmlRenderer;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<LessonSnapshotDTO>> versionsByProject = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, LessonSnapshotDTO> versionById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ExportArtifact> exports = new ConcurrentHashMap<>();

    public MockLessonVersionService(TaskEventPublisher taskEventPublisher,
                                    LessonQualityGateValidator qualityGateValidator,
                                    LessonHtmlRenderer htmlRenderer) {
        this.taskEventPublisher = taskEventPublisher;
        this.qualityGateValidator = qualityGateValidator;
        this.htmlRenderer = htmlRenderer;
    }

    @Override
    public ValidationResultDTO validateCandidate(LessonCandidateDTO candidate) {
        List<QualityGateItemDTO> items = qualityGateValidator.validate(candidate);
        List<String> errors = items.stream()
                .filter(item -> "FAIL".equals(item.status()))
                .map(item -> item.ruleId() + ": " + item.message()
                        + (item.fixHint() == null || item.fixHint().isBlank()
                        ? "" : "（修复建议：" + item.fixHint() + "）"))
                .toList();
        return errors.isEmpty() ? ValidationResultDTO.ok() : ValidationResultDTO.fail(errors);
    }

    @Override
    public synchronized VersionCommitResultDTO commitAndRenderHtml(String projectId, LessonCandidateDTO candidate, String commitNote) {
        return commitSnapshot(projectId, candidate, commitNote);
    }

    public List<LessonVersionSummaryDTO> listProjectVersions(String projectId) {
        CopyOnWriteArrayList<LessonSnapshotDTO> list = ensureProjectSeed(projectId);
        return list.stream()
                .sorted(Comparator.comparingInt(LessonSnapshotDTO::versionNo).reversed())
                .map(s -> new LessonVersionSummaryDTO(
                        s.versionId(), s.projectId(), s.lessonId(), s.versionNo(),
                        s.parentVersionId(), s.title(), s.commitNote(), s.previewUrl(), s.createdAt()
                ))
                .toList();
    }

    public LessonSnapshotDTO getVersion(String versionId) {
        LessonSnapshotDTO snapshot = versionById.get(versionId);
        if (snapshot == null) {
            throw new BusinessException(ErrorCode.VERSION_NOT_FOUND, "课时版本不存在: " + versionId);
        }
        return snapshot;
    }

    public synchronized VersionCommitResultDTO applyPatch(String versionId, LessonPatchRequest req) {
        LessonSnapshotDTO base = getVersion(req.baseVersionId() != null ? req.baseVersionId() : versionId);
        CopyOnWriteArrayList<LessonSnapshotDTO> list = ensureProjectSeed(base.projectId());
        LessonSnapshotDTO latest = list.get(list.size() - 1);
        if (!latest.versionId().equals(base.versionId())) {
            throw new BusinessException(
                    ErrorCode.VERSION_CONFLICT,
                    "基准版本已过期：当前最新版本为 v" + latest.versionNo() + " (" + latest.versionId() + ")，请刷新后重试",
                    Map.of("latestVersionId", latest.versionId(), "latestVersionNo", latest.versionNo())
            );
        }

        boolean found = false;
        List<LessonBlockDTO> updatedBlocks = new ArrayList<>();
        for (LessonBlockDTO b : base.blocks()) {
            if (b.blockId().equals(req.blockId())) {
                found = true;
                String newMarkdown = req.mode() == PatchMode.MANUAL
                        ? req.instructionOrContent()
                        : appendAiPatchNote(b.markdownContent(), req.instructionOrContent());
                // 完整保留互动课时扩展字段（sectionLabel / calloutType / exercisePayload / terms），避免局部修订丢失元数据
                updatedBlocks.add(new LessonBlockDTO(
                        b.blockId(),
                        b.blockType(),
                        b.title(),
                        newMarkdown,
                        b.codePayload(),
                        b.citedChunkIds(),
                        b.sectionLabel(),
                        b.calloutType(),
                        b.exercisePayload(),
                        b.terms()
                ));
            } else {
                updatedBlocks.add(b);
            }
        }
        if (!found) {
            throw new BusinessException(ErrorCode.BLOCK_NOT_FOUND, "未找到目标块: " + req.blockId());
        }

        LessonCandidateDTO nextCandidate = new LessonCandidateDTO(
                base.title(), base.learningObjectives(), "大二计算机专业", 45, updatedBlocks
        );
        return commitSnapshot(base.projectId(), nextCandidate,
                "局部修改块 [" + req.blockId() + "] (" + req.mode() + ")");
    }

    public String renderPreviewHtml(String versionId) {
        return htmlRenderer.render(getVersion(versionId));
    }

    public LessonExportResponse createExport(String versionId, ExportFormat format) {
        if (format == null) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_EXPORT_FORMAT);
        }
        LessonSnapshotDTO snapshot = getVersion(versionId);
        String exportId = IdGenerator.prefixed("exp-", 10);
        String taskId = taskEventPublisher.createTask(snapshot.projectId(), TaskType.EXPORT,
                "开始导出 " + format + " 课件（v" + snapshot.versionNo() + "）");

        String fileName = "lesson-v" + snapshot.versionNo() + "." + format.name().toLowerCase();
        String content = format == ExportFormat.HTML
                ? htmlRenderer.render(snapshot)
                : "[Mock " + format + " 导出占位文件]\n标题: " + snapshot.title()
                + "\n版本: v" + snapshot.versionNo() + "\n说明: 区块 4 正式接入 Apache POI 后将输出真实 " + format + " 二进制文件。\n";
        String contentType = switch (format) {
            case HTML -> "text/html; charset=UTF-8";
            case DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case PPTX -> "application/vnd.openxmlformats-officedocument.presentationml.presentation";
        };
        exports.put(exportId, new ExportArtifact(fileName, contentType, content.getBytes(StandardCharsets.UTF_8)));

        String downloadUrl = "/api/exports/" + exportId + "/download";
        taskEventPublisher.updateProgress(taskId, TaskStatus.SUCCEEDED, 100,
                format + " 课件导出完成", Map.of("exportId", exportId, "downloadUrl", downloadUrl, "format", format.name()));
        return new LessonExportResponse(exportId, taskId, "SUCCEEDED", downloadUrl);
    }

    public ExportArtifact getExportArtifact(String exportId) {
        ExportArtifact artifact = exports.get(exportId);
        if (artifact == null) {
            throw new BusinessException(ErrorCode.EXPORT_NOT_READY, "导出产物不存在或尚未就绪: " + exportId);
        }
        return artifact;
    }

    @Override
    public List<CodeBlockDTO> getCodeBlocks(String versionId) {
        LessonSnapshotDTO s = getVersion(versionId);
        return s.blocks().stream()
                .filter(b -> b.blockType() == BlockType.CODE && b.codePayload() != null)
                .map(b -> new CodeBlockDTO(s.versionId(), b.blockId(), b.title(),
                        b.codePayload().language(), b.codePayload().sourceCode()))
                .toList();
    }

    @Override
    public Optional<CodeBlockDTO> getCodeBlock(String versionId, String blockId) {
        return getCodeBlocks(versionId).stream()
                .filter(cb -> cb.blockId().equals(blockId))
                .findFirst();
    }

    private VersionCommitResultDTO commitSnapshot(String projectId,
                                                  LessonCandidateDTO candidate,
                                                  String commitNote) {
        List<QualityGateItemDTO> qualityGate = qualityGateValidator.validateOrThrow(candidate);
        List<TermGlossDTO> glossary = aggregateGlossary(candidate.blocks());
        CopyOnWriteArrayList<LessonSnapshotDTO> list = ensureProjectSeed(projectId);
        LessonSnapshotDTO latest = list.isEmpty() ? null : list.get(list.size() - 1);
        int nextNo = latest == null ? 1 : latest.versionNo() + 1;
        String lessonId = latest == null ? "lesson-" + projectId : latest.lessonId();
        String parentId = latest == null ? null : latest.versionId();
        String versionId = IdGenerator.prefixed("ver-", 10);
        Instant now = Instant.now();
        String previewUrl = "/api/versions/" + versionId + "/preview";

        LessonSnapshotDTO snapshot = new LessonSnapshotDTO(
                versionId, projectId, lessonId, nextNo, parentId,
                candidate.title(),
                candidate.learningObjectives() == null ? List.of() : candidate.learningObjectives(),
                candidate.blocks() == null ? List.of() : candidate.blocks(),
                previewUrl,
                commitNote == null ? "提交新版本 v" + nextNo : commitNote,
                now,
                glossary,
                qualityGate
        );
        list.add(snapshot);
        versionById.put(versionId, snapshot);

        return new VersionCommitResultDTO(versionId, lessonId, nextNo, parentId, previewUrl, snapshot.commitNote(), now);
    }

    private CopyOnWriteArrayList<LessonSnapshotDTO> ensureProjectSeed(String projectId) {
        return versionsByProject.computeIfAbsent(projectId, pid -> {
            CopyOnWriteArrayList<LessonSnapshotDTO> list = new CopyOnWriteArrayList<>();
            String versionId = "ver-demo-" + pid.replaceAll("[^a-zA-Z0-9]", "");
            String pyCode = """
                    nums = [10, 20, 30, 40]
                    total = 0
                    for i, val in enumerate(nums):
                        total = total + val
                        print(f"step {i}: val={val}, total={total}")
                    print("final total =", total)
                    """.strip();
            String title = "数据结构：单链表原理与遍历演示（初始示例版）";
            List<String> objectives = List.of(
                    "理解单链表结点的指针串联机制",
                    "掌握链表遍历与累加调试方法"
            );
            List<LessonBlockDTO> blocks = List.of(
                    new LessonBlockDTO("blk_intro_01", BlockType.INTRO, "一、课堂导入",
                            "通过动态内存分配案例引入链式存储结构，对比数组与链表的适用场景。", null, List.of("chunk-demo-01")),
                    new LessonBlockDTO("blk_kp_01", BlockType.KNOWLEDGE, "二、单链表核心操作",
                            "单链表插入结点时务必遵守先连后继、再改前驱的原则（s.next = p.next; p.next = s），防止断链。", null, List.of("chunk-demo-02")),
                    new LessonBlockDTO("blk_code_01", BlockType.CODE, "三、Python 累加遍历代码互动",
                            "请在「代码互动调试」标签页中点击第 3~4 行设置断点并单步观察 i、val、total 变量变化。",
                            new CodePayloadDTO("python", pyCode), List.of("chunk-demo-03")),
                    new LessonBlockDTO("blk_summary_01", BlockType.SUMMARY, "四、课堂总结",
                            "回顾单链表时间复杂度：随机访问 O(n)，已知位置插删 O(1)。", null, List.of("chunk-demo-03"))
            );
            List<QualityGateItemDTO> seedGate = qualityGateValidator.validate(
                    new LessonCandidateDTO(title, objectives, null, null, blocks));
            LessonSnapshotDTO v1 = new LessonSnapshotDTO(
                    versionId,
                    pid,
                    "lesson-" + pid,
                    1,
                    null,
                    title,
                    objectives,
                    blocks,
                    "/api/versions/" + versionId + "/preview",
                    "初始化示例版本 v1",
                    Instant.now(),
                    aggregateGlossary(blocks),
                    seedGate
            );
            list.add(v1);
            versionById.put(versionId, v1);
            return list;
        });
    }

    /**
     * Merges the terms declared on all blocks into one ordered, de-duplicated
     * glossary. The first non-blank definition for each term wins.
     */
    private static List<TermGlossDTO> aggregateGlossary(List<LessonBlockDTO> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        Map<String, TermGlossDTO> merged = new LinkedHashMap<>();
        for (LessonBlockDTO block : blocks) {
            if (block == null || block.terms() == null) {
                continue;
            }
            for (TermGlossDTO term : block.terms()) {
                if (term == null || isBlank(term.term())) {
                    continue;
                }
                String key = term.term().trim();
                TermGlossDTO existing = merged.get(key);
                if (existing == null) {
                    merged.put(key, new TermGlossDTO(key, term.formalDef(), term.plainAnalogy()));
                } else {
                    String formalDef = isBlank(existing.formalDef()) ? term.formalDef() : existing.formalDef();
                    String plainAnalogy = isBlank(existing.plainAnalogy()) ? term.plainAnalogy() : existing.plainAnalogy();
                    merged.put(key, new TermGlossDTO(key, formalDef, plainAnalogy));
                }
            }
        }
        return List.copyOf(merged.values());
    }

    private static String appendAiPatchNote(String existing, String instruction) {
        String note = "> [AI 局部补丁优化] " + instruction;
        return isBlank(existing) ? note : existing + "\n\n" + note;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public record ExportArtifact(String fileName, String contentType, byte[] bytes) {
    }
}
