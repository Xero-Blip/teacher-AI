package com.teacherai.block5.runtime;

import com.teacherai.contract.sandbox.DebugCommandRequest;
import com.teacherai.contract.sandbox.DebugEventDTO;

import java.util.List;
import java.util.function.Consumer;

/**
 * 区块 5 调试运行时策略抽象（“协议稳定、内核可演进”核心解耦点）。
 *
 * <p>上层会话网关（Controller / SessionManager）仅面向本接口交互，底层可按配置平滑切换：</p>
 * <ul>
 *   <li>第一阶：{@code MockStepRuntime}（零外部依赖，离线教学演示保底）；</li>
 *   <li>第二阶：{@code PythonBdbSandboxRuntime}（受限子进程 + {@code bdb.Bdb} 真实行级断点与变量观测）；</li>
 *   <li>加分阶：{@code DockerSandboxRuntime}（无网、只读文件系统、限核限内存一次性容器隔离）。</li>
 * </ul>
 */
public interface DebugRuntimeAdapter {

    /** 当前运行时标识（如 {@code MOCK_STEP} / {@code PYTHON_BDB} / {@code DOCKER_PYTHON}）。 */
    String runtimeMode();

    /** 返回该运行时支持的语言列表（小写，如 {@code python}）。 */
    List<String> supportedLanguages();

    /** 返回当前运行时的调试能力清单（如 {@code BREAKPOINT / STEP_OVER / INSPECT_LOCALS / TIMEOUT_GUARD}）。 */
    List<String> capabilities();

    /** 启动并绑定一个调试执行上下文，通过回调向会话网关异步推送标准 {@link DebugEventDTO}。 */
    void startSession(String sessionId, String language, String sourceCode, Consumer<DebugEventDTO> eventSink);

    /** 下发标准调试指令（设断点 / 运行 / 单步 / 继续 / 停止）。 */
    void executeCommand(String sessionId, DebugCommandRequest command);

    /** 销毁底层进程或容器，保证零僵尸进程残留。 */
    void destroySession(String sessionId);
}
