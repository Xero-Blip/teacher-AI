/**
 * 区块 1 · 统一异步任务中心与 SSE 实时推送总线（数据表前缀：{@code sys_async_task}）。
 *
 * <p>对外通过 {@link com.teacherai.contract.task.TaskEventPublisher} 服务区块 2（解析）、区块 3（编排）
 * 与区块 4（导出）三大异步长耗时场景，保证状态机单向演进（{@code PENDING -> RUNNING -> SUCCEEDED / FAILED}），
 * 并在数据库事务提交（afterCommit）后再向前端 SSE 订阅流广播事件。</p>
 */
package com.teacherai.block1.task;
