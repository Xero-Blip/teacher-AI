/**
 * 区块 1 · 统一 AI 模型适配中台、调用审计与语音转写子域（数据表前缀：{@code sys_model_log}）。
 *
 * <p>采用适配器模式（Adapter）对外暴露单一契约 {@link com.teacherai.contract.model.ModelAdapterClient}：</p>
 * <ul>
 *   <li>{@code app.ai.mock=false}：启用 {@link com.teacherai.block1.ai.OpenAiCompatibleModelAdapterClient}（统一对接 DeepSeek / 通义千问 / 智谱 / OpenAI 等兼容协议）；</li>
 *   <li>{@code app.ai.mock=true}（默认）：启用 {@link com.teacherai.block1.ai.mock.MockModelAdapterClient}（零网络、零费用离线确定性数据）。</li>
 * </ul>
 * <p>所有区块 2/3/4 均严禁直连第三方模型 HTTP 接口，统一经由此中台完成限流重试、JSON 清洗与耗时审计。</p>
 */
package com.teacherai.block1.ai;
