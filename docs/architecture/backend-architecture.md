# Teacher-AI 后端架构设计与代码讲解指南

> 本文档面向 **小组分工开发** 与 **课程答辩看代码现场讲解**，将 7 模块 Maven 工程的物理边界、分层职责、核心业务链路与演示走查路线浓缩在一页。

---

## 一、总体架构与 7 模块物理隔离

后端采用 **Spring Boot 4.2 + JDK 21 + Maven 多模块物理隔离（Modular Monolith）** 架构：
- **编译期硬隔离**：`block1 ~ block5` 在各自的 `pom.xml` 中 **只允许依赖 `common-contract`**，彼此之间不可互相引用内部类（`Controller / Service / Entity / Repository`）。
- **运行期统一装配**：`app-bootstrap` 是唯一可执行启动模块，通过 `teacherai.mock.*` 开关决定每个区块加载真实实现还是 Mock 实现，支持 5 位组员零阻塞并行联调。
- **自动化架构守护**：`app-bootstrap` 内置 `ArchitectureGuardrailTest`，每次执行 `mvn test` 自动扫描全仓库源码校验跨模块引用与分模块数据库表前缀。

```mermaid
flowchart TB
    FE["Frontend (Vue 3 + Element Plus 三栏工作台)"]

    subgraph BOOT["app-bootstrap（唯一启动与聚合入口 / Swagger 聚合）"]
        APP["TeacherAiApplication + application.yml"]
    end

    subgraph CONTRACT["common-contract（零业务依赖 · 跨模块唯一通信契约）"]
        C_COMMON["common: ApiResponse / ErrorCode / ProjectOwnershipChecker"]
        C_MODEL["model: ModelAdapterClient"]
        C_TASK["task: TaskEventPublisher"]
        C_KB["knowledge: KnowledgeRetrievalService"]
        C_LESSON["lesson: LessonVersionService / LessonCodeQueryService"]
        C_CHAT["chat & sandbox: 会话 / 意图 / 调试协议 DTO"]
    end

    subgraph BLOCKS["五区块物理隔离（各区块仅依赖 common-contract）"]
        B1["block1-infra-ai\n(表前缀 sys_)\nweb / project / task / ai / system"]
        B2["block2-knowledge-rag\n(表前缀 kb_)\n多格式解析 + 滑动窗口切片 + 混合 RAG"]
        B3["block3-orchestration\n(表前缀 chat_)\n多轮对话状态机 + 四阶段教学编排"]
        B4["block4-lesson-export\n(表前缀 lesson_)\n不可变版本快照 + 409 冲突 + 多格式导出"]
        B5["block5-code-sandbox\n(表前缀 sandbox_)\n统一调试协议 + 可演进隔离沙箱"]
    end

    FE -->|"REST / SSE (X-Teacher-Id, X-Trace-Id)"| BOOT
    BOOT --> B1 & B2 & B3 & B4 & B5
    B1 -.实现.-> C_COMMON & C_MODEL & C_TASK
    B2 -.实现.-> C_KB
    B2 -.调用.-> C_COMMON & C_MODEL & C_TASK
    B3 -.调用.-> C_COMMON & C_MODEL & C_TASK & C_KB & C_LESSON
    B4 -.实现.-> C_LESSON
    B4 -.调用.-> C_COMMON & C_MODEL & C_TASK
    B5 -.调用.-> C_LESSON
```

---

## 二、跨模块契约依赖矩阵（答辩必看）

| 契约接口（`common-contract`） | 提供方模块 | 调用方模块 | 职责说明 |
| --- | --- | --- | --- |
| `ProjectOwnershipChecker` | `block1-infra-ai` (`project.ProjectService`) | `block1 / 2 / 3 / 4` | 校验项目存在且归属当前教师（40401 / 40300） |
| `TaskEventPublisher` | `block1-infra-ai` (`task.TaskEventService`) | `block2 / 3 / 4` | 统一异步任务状态机落库 + 事务提交后 SSE 广播 |
| `ModelAdapterClient` | `block1-infra-ai` (`ai.*`) | `block2 / 3 / 4` | 统一大模型对话、结构化输出、向量化、ASR 与视觉理解 |
| `KnowledgeRetrievalService` | `block2-knowledge-rag` (`service` / `mock`) | `block3`（及 `block4` 核验） | 绑定资料范围的混合 RAG 检索与 `chunkId` 真实性核验 |
| `LessonVersionService` | `block4-lesson-export` (`service` / `mock`) | `block3` | 候选课时多维规则校验与不可变快照提交渲染 |
| `LessonCodeQueryService` | `block4-lesson-export` (`service` / `mock`) | `block5` | 只读拉取某版本内的代码块源码与语言（防越权修改） |

---

## 三、核心模块内部分层规范

### 3.1 `block1-infra-ai`：按“五大能力子域”组织

```text
com.teacherai.block1
├── web/          # HTTP 横切治理四件套：TraceIdFilter → TeacherAuthInterceptor → ApiResponseTraceAdvice → GlobalExceptionHandler
├── project/      # 备课项目与多租户归属校验（sys_project）+ DemoProjectInitializer
├── task/         # 异步任务状态机（sys_async_task）+ 线程安全 SseHub（CAS 上限 + 25s 心跳 + afterCommit 广播）
├── ai/           # 统一大模型中台（OpenAiCompatibleModelAdapterClient / JsonPayloadCleaner / AudioTranscribe / sys_model_log）
│   └── mock/     # MockModelAdapterClient（app.ai.mock=true 时离线保底）
└── system/       # 系统运行态观测与 Mock 开关总控（SystemController / SystemInfoDTO / MockFlagsProperties / InfraProperties）
```

**HTTP 横切治理流水线**（所有 5 个区块的 REST 请求均自动享受，无需业务模块重复编写模板代码）：

```mermaid
flowchart LR
    REQ["HTTP 请求"] --> F1["1. TraceIdFilter\n生成/透传 X-Trace-Id 写入 MDC"]
    F1 --> F2["2. TeacherAuthInterceptor\n解析 X-Teacher-Id / Bearer / ?teacherId\n写入 TeacherContext ThreadLocal"]
    F2 --> CTRL["3. Block1~5 Controller\n只写 ApiResponse.ok(data)"]
    CTRL -->|正常返回| A1["4a. ApiResponseTraceAdvice\nResponseBodyAdvice 自动补齐 traceId"]
    CTRL -->|抛出异常| A2["4b. GlobalExceptionHandler\n统一收敛为标准错误码 + 安全文案 + traceId"]
    A1 & A2 --> RESP["标准 JSON 响应 + X-Trace-Id 响应头"]
```

### 3.2 `block2-knowledge-rag`：完整 RAG 流水线分层

```text
com.teacherai.block2
├── config/       # KnowledgeProperties + KnowledgeRagConfiguration（有界线程池）+ @ConditionalOnRealKnowledgeRag
├── controller/   # MaterialController（薄入口 + 主线程归属校验）
├── service/      # MaterialService（秒传去重/事务后投递）+ MaterialStorageService + SlidingWindowChunker + KnowledgeRetrievalServiceImpl
├── worker/       # MaterialParseWorker（异步状态机：PENDING → PARSING → READY / FAILED）
├── parser/       # 策略模式：MaterialParserRegistry + PDF/PPTX/DOCX/Text/Media 五大解析器 + SourceLocator 统一锚点
├── index/        # 本地向量索引层：VectorIndexService（批量 embed + 细粒度加锁懒加载）+ QueryTerms（中文二元组关键词通道）
├── repository/   # KbMaterialRepository / KbChunkRepository + Entity（表前缀 kb_）
└── mock/         # MockMaterialController + MockKnowledgeRetrievalService（Mock 模式下与真实链路完全互斥）
```

### 3.3 `block3 / block4 / block5`：标准分层与可演进抽象

- **`block3-orchestration`**：`Controller`（薄入口）→ `SessionService`（多轮意图状态机）→ `LessonOrchestrator`（有界线程池四阶段编排），预留 `controller / service / state / repository` 供真实实现落位。
- **`block4-lesson-export`**：`Controller`（薄入口 + 归属校验）→ `VersionService`（不可变快照 + 40901 乐观锁 + 无损块级补丁 + 只读代码块查询）→ `Validator`（规则校验）+ `HtmlRenderer`（HTML 预览），预留 `validator / render / repository` 供 Apache POI 导出落位。
- **`block5-code-sandbox`**：新增 `DebugRuntimeAdapter` 策略抽象接口，上层调试网关与底层执行内核（`MockStepRuntime` / `PythonBdbSandboxRuntime` / `DockerSandboxRuntime`）彻底解耦。

---

## 四、主业务编排时序图（一键生成课时闭环）

```mermaid
sequenceDiagram
    actor Teacher as 教师工作台
    participant B3 as Block3 编排引擎
    participant B1T as Block1 任务/SSE总线
    participant B2 as Block2 RAG 检索
    participant B1A as Block1 AI 中台
    participant B4 as Block4 版本与渲染

    Teacher->>B3: POST /api/sessions/{id}/generate
    B3->>B1T: createTask(GENERATE, 0%)
    B1T-->>Teacher: SSE task_update (PENDING, afterCommit)
    B3-->>Teacher: 立即返回 {taskId, snapshotId}

    B3->>B2: searchEvidence(projectId, topic, boundMaterialIds)
    B2-->>B3: Top-K EvidenceChunkDTO（带 P.x / Slide x 锚点）
    B3->>B1T: updateProgress(20%, 证据检索完成)

    B3->>B1A: generateStructured(意图 + 证据, LessonCandidateDTO)
    B1A-->>B3: 清洗 JSON 并反序列化为候选课时
    B3->>B1T: updateProgress(50%, 候选草稿已生成)

    B3->>B4: validateCandidate(candidate)
    B4-->>B3: ValidationResultDTO + 引用白名单核验
    B3->>B1T: updateProgress(75%, 校验通过)

    B3->>B4: commitAndRenderHtml(projectId, candidate)
    B4-->>B3: 不可变版本 v1 + previewUrl
    B3->>B1T: updateProgress(100%, SUCCEEDED, {versionId, previewUrl})
    B1T-->>Teacher: SSE task_update (100% 完成，刷新教案画布)
```

---

## 五、5 分钟看代码现场讲解路线图（答辩脚本）

建议答辩时直接打开 IDE，按以下 **5 站路线** 顺序点开源码，逻辑连贯、层层递进：

| 站次 | 讲解时长 | 打开的关键文件 | 核心讲解话术（3 句话讲透） |
| --- | --- | --- | --- |
| **第 1 站：全局鸟瞰** | 40 秒 | `backend/pom.xml`、`TeacherAiApplication.java`、`application.yml` | 展示 7 模块 Maven 骨架如何把 5 位组员的代码物理隔离；`app-bootstrap` 是唯一启动入口，通过 `teacherai.mock.*` 控制各区块并行开发与逐一联调。 |
| **第 2 站：横切底座与异步总线** | 1 分钟 | `block1/web/`（4 个核心类）、`block1/task/TaskEventService.java`、`block1/task/SseHub.java` | 展示请求的 Filter → Interceptor → ResponseBodyAdvice → ExceptionHandler 四件套如何让全系统零侵入获得鉴权与 `traceId`；重点讲 `TaskEventService` 的 **afterCommit 事务提交后广播 SSE** 与 `SseHub` 的 CAS 并发防泄漏。 |
| **第 3 站：统一 AI 中台** | 40 秒 | `block1/ai/OpenAiCompatibleModelAdapterClient.java`、`JsonPayloadCleaner.java` | 展示 Adapter 模式屏蔽厂商差异与 API Key，模板方法 `executeAudited` 统一做重试、审计与超时保护，`JsonPayloadCleaner` 用平衡括号扫描处理模型脏输出。 |
| **第 4 站：真实 RAG 引擎** | 1 分钟 | `block2/config/ConditionalOnRealKnowledgeRag.java`、`MaterialService.java`、`MaterialParseWorker.java`、`parser/MaterialParserRegistry.java`、`index/VectorIndexService.java`、`service/KnowledgeRetrievalServiceImpl.java` | 顺着数据流讲：上传秒传去重 → 事务提交后再投递有界线程池 → 策略模式按格式解析保留 `P.x / Slide x` 锚点 → 滑动窗口切片 → 向量余弦 + 中文二元组混合打分 Top-K 召回。 |
| **第 5 站：编排/版本/沙箱与架构守护** | 1 分钟 | `block3/mock/MockLessonOrchestrator.java`、`block4/mock/MockLessonVersionService.java`、`block5/runtime/DebugRuntimeAdapter.java`、`ArchitectureGuardrailTest.java` | 展示跨模块全走 `common-contract`（零内部 import）；演示 `block4` 不可变快照与 `40901` 乐观锁冲突拦截、`block5` 运行时抽象；最后展示 `ArchitectureGuardrailTest` 用自动化测试守住团队架构红线。 |
