/**
 * 区块 1 · Web 横切治理层（HTTP 请求生命周期四件套）。
 *
 * <p>单次 HTTP 请求经过本包的固定流水线，统一处理非业务横切关注点，业务模块无需重复编写模板代码：</p>
 * <ol>
 *   <li>{@link com.teacherai.block1.web.TraceIdFilter}：入口生成或透传 {@code X-Trace-Id}，写入 SLF4J MDC 并在响应头回传；</li>
 *   <li>{@link com.teacherai.block1.web.TeacherAuthInterceptor}：解析教师身份写入 {@link com.teacherai.block1.web.TeacherContext}（请求结束后自动清理 ThreadLocal）；</li>
 *   <li>{@link com.teacherai.block1.web.ApiResponseTraceAdvice}：响应写出前统一为全部 5 个区块的 {@code ApiResponse} 补齐 {@code traceId}；</li>
 *   <li>{@link com.teacherai.block1.web.GlobalExceptionHandler}：拦截业务异常与框架异常，统一收敛为标准 HTTP 状态码与 {@code ApiResponse}。</li>
 * </ol>
 */
package com.teacherai.block1.web;
