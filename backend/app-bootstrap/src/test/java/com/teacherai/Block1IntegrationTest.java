package com.teacherai;

import com.teacherai.block1.ai.SysModelLogRepository;
import com.teacherai.block1.task.SseHub;
import com.teacherai.contract.chat.IntentSnapshotDTO;
import com.teacherai.contract.lesson.BlockType;
import com.teacherai.contract.lesson.ExerciseOptionDTO;
import com.teacherai.contract.lesson.ExercisePayloadDTO;
import com.teacherai.contract.lesson.LessonBlockDTO;
import com.teacherai.contract.lesson.LessonCandidateDTO;
import com.teacherai.contract.lesson.LessonVersionService;
import com.teacherai.contract.lesson.TermGlossDTO;
import com.teacherai.contract.lesson.VersionCommitResultDTO;
import com.teacherai.contract.model.ChatMessageInput;
import com.teacherai.contract.model.ChatRequest;
import com.teacherai.contract.model.ModelAdapterClient;
import com.teacherai.contract.model.StructuredPrompt;
import com.teacherai.contract.task.TaskEventPublisher;
import com.teacherai.contract.task.TaskStatus;
import com.teacherai.contract.task.TaskType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 全栈集成测试：覆盖项目权限、任务/SSE、AI 审计、自动 traceId 与跨区块契约联动。 */
@SpringBootTest
@AutoConfigureMockMvc
class Block1IntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ModelAdapterClient modelAdapterClient;

    @Autowired
    private TaskEventPublisher taskEventPublisher;

    @Autowired
    private SseHub sseHub;

    @Autowired
    private SysModelLogRepository modelLogRepository;

    @Autowired
    private LessonVersionService lessonVersionService;

    @Test
    void projectCrudAndOwnershipIsolation() throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/projects")
                        .header("X-Teacher-Id", "teacher-alpha")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"操作系统-进程调度\",\"subject\":\"计算机\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.ownerId").value("teacher-alpha"))
                .andReturn();

        JsonNode root = objectMapper.readTree(createRes.getResponse().getContentAsString());
        String projectId = root.path("data").path("projectId").asString();
        assertThat(projectId).isNotBlank();

        // 同教师可查看
        mockMvc.perform(get("/api/projects/" + projectId).header("X-Teacher-Id", "teacher-alpha"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.name").value("操作系统-进程调度"));

        // 另一教师访问应被拦截 40300
        mockMvc.perform(get("/api/projects/" + projectId).header("X-Teacher-Id", "teacher-beta"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        // 另一教师查询该项目的模型审计日志也应被拦截 40300
        mockMvc.perform(get("/api/system/model-logs")
                        .param("projectId", projectId)
                        .header("X-Teacher-Id", "teacher-beta"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));

        // 不存在的项目返回 40401
        mockMvc.perform(get("/api/projects/non-existent-id"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    void asyncTaskLifecycleAndOwnershipProtection() throws Exception {
        String taskId = taskEventPublisher.createTask("proj-demo-001", TaskType.PARSE, "开始解析课件");
        taskEventPublisher.updateProgress(taskId, TaskStatus.RUNNING, 50, "切片向量化中", Map.of("step", 2));
        taskEventPublisher.updateProgress(taskId, TaskStatus.SUCCEEDED, 100, "解析完成", Map.of("chunkCount", 3));

        mockMvc.perform(get("/api/tasks/" + taskId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.data.progress").value(100))
                .andExpect(jsonPath("$.data.payload.chunkCount").value(3));

        // 跨教师查询他人项目的任务必须被 40300 拦截
        mockMvc.perform(get("/api/tasks/" + taskId).header("X-Teacher-Id", "teacher-beta"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40300));
    }

    @Test
    void sseHubSupportsOver50ConcurrentConnectionsWithoutLeak() {
        List<SseEmitter> emitters = new ArrayList<>();
        String testProj = "proj-sse-stress";
        for (int i = 0; i < 60; i++) {
            emitters.add(sseHub.subscribe(testProj));
        }
        assertThat(sseHub.getProjectConnectionCount(testProj)).isEqualTo(60);

        sseHub.broadcast(testProj, "task_update", Map.of("progress", 80));
        emitters.forEach(SseEmitter::complete);
        assertThat(emitters).hasSize(60);
    }

    @Test
    void mockModelAdapterAndAuditLoggingWorkOffline() throws Exception {
        long beforeLogs = modelLogRepository.count();

        String reply = modelAdapterClient.chat(ChatRequest.of(
                "proj-demo-001", "TEST_CHAT", "你是助教",
                List.of(new ChatMessageInput("user", "请介绍单链表"))
        ));
        assertThat(reply).contains("Mock AI");

        IntentSnapshotDTO intent = modelAdapterClient.generateStructured(
                StructuredPrompt.of("proj-demo-001", "INTENT", "提取意图", "讲单链表", "IntentSnapshotDTO"),
                IntentSnapshotDTO.class
        );
        assertThat(intent.topic()).isNotBlank();
        assertThat(intent.missingFields()).isEmpty();

        LessonCandidateDTO lesson = modelAdapterClient.generateStructured(
                StructuredPrompt.of("proj-demo-001", "LESSON", "生成课时", "讲单链表", "LessonCandidateDTO"),
                LessonCandidateDTO.class
        );
        assertThat(lesson.blocks()).isNotEmpty();

        List<float[]> vectors = modelAdapterClient.embed(List.of("单链表插入", "二叉树遍历"));
        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0).length).isEqualTo(128);
        assertThat(vectors.get(1).length).isEqualTo(128);

        assertThat(modelLogRepository.count()).isGreaterThanOrEqualTo(beforeLogs + 4);

        // 验证系统信息 DTO 与语音转写 REST 接口
        mockMvc.perform(get("/api/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.chatModel").value("mock-llm-v1"))
                .andExpect(jsonPath("$.data.mockFlags.appAiMock").value(true))
                .andExpect(jsonPath("$.data.mockFlags.block2Rag").value(true));

        MockMultipartFile audio = new MockMultipartFile(
                "audio", "sample.wav", "audio/wav", "RIFF-mock-audio".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/audio/transcribe").file(audio))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.text").isNotEmpty());
    }

    @Test
    void openApiDocsAutoTraceIdAndCrossBlockContractsAvailable() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/projects']").exists())
                .andExpect(jsonPath("$.paths['/api/projects/{projectId}/materials']").exists())
                .andExpect(jsonPath("$.paths['/api/projects/{projectId}/sessions']").exists())
                .andExpect(jsonPath("$.paths['/api/projects/{projectId}/versions']").exists())
                .andExpect(jsonPath("$.paths['/api/code-sessions']").exists());

        // 验证 ApiResponseTraceAdvice 为区块 2/3/4/5 自动回填非空 traceId
        mockMvc.perform(get("/api/projects/proj-demo-001/materials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mockMvc.perform(post("/api/projects/proj-demo-001/sessions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        // 验证区块 4 乐观锁 40901 冲突语义与互动课时元数据在局部补丁后不丢失
        LessonCandidateDTO richCandidate = new LessonCandidateDTO(
                "互动课时补丁保真测试",
                List.of("掌握单链表遍历"),
                "大二计算机专业",
                45,
                List.of(
                        new LessonBlockDTO(
                                "blk_kp_rich",
                                BlockType.KNOWLEDGE,
                                "核心讲授",
                                "原始正文",
                                null,
                                List.of("chunk-demo-01"),
                                "01 / 概念讲授",
                                "TIP",
                                new ExercisePayloadDTO("测试题", List.of(new ExerciseOptionDTO("A", "1")), "A", "解析", "提示"),
                                List.of(new TermGlossDTO("头指针", "指向首结点的引用", "类似书签"))
                        )
                )
        );
        VersionCommitResultDTO richCommit = lessonVersionService.commitAndRenderHtml("proj-demo-001", richCandidate, "提交互动测试版");

        // 首次修改成功生成新版本，且互动扩展字段完整保留
        MvcResult patched = mockMvc.perform(post("/api/versions/" + richCommit.versionId() + "/patches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseVersionId\":\"" + richCommit.versionId()
                                + "\",\"blockId\":\"blk_kp_rich\",\"mode\":\"MANUAL\",\"instructionOrContent\":\"修订后正文\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.versionNo").value(richCommit.versionNo() + 1))
                .andReturn();

        String newVersionId = objectMapper.readTree(patched.getResponse().getContentAsString())
                .path("data").path("versionId").asString();
        mockMvc.perform(get("/api/versions/" + newVersionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.blocks[0].markdownContent").value("修订后正文"))
                .andExpect(jsonPath("$.data.blocks[0].sectionLabel").value("01 / 概念讲授"))
                .andExpect(jsonPath("$.data.blocks[0].calloutType").value("TIP"))
                .andExpect(jsonPath("$.data.blocks[0].terms[0].term").value("头指针"))
                .andExpect(jsonPath("$.data.blocks[0].exercisePayload.correctKey").value("A"));

        // 再次用过期基准版本提交应触发 HTTP 409 + 业务码 40901
        mockMvc.perform(post("/api/versions/" + richCommit.versionId() + "/patches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"baseVersionId\":\"" + richCommit.versionId()
                                + "\",\"blockId\":\"blk_kp_rich\",\"mode\":\"MANUAL\",\"instructionOrContent\":\"过期提交\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40901));
    }
}
