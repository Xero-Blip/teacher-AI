/**
 * 跨模块异步任务与 SSE 进度推送契约包。
 *
 * <ul>
 *   <li><b>提供方</b>：{@code block1-infra-ai}（统一维护 {@code sys_async_task} 与项目级 {@code SseHub}）；</li>
 *   <li><b>调用方</b>：{@code block2}（资料解析）、{@code block3}（课时编排）、{@code block4}（课件导出）。</li>
 * </ul>
 */
package com.teacherai.contract.task;
