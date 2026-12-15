/**
 * 大模型与多模态适配契约包。
 *
 * <ul>
 *   <li><b>提供方</b>：{@code block1-infra-ai}（按 {@code app.ai.mock} 切换真实 OpenAI 兼容适配或 Mock 适配）；</li>
 *   <li><b>调用方</b>：{@code block2-knowledge-rag}（向量化 / 音视频转写与关键帧）、{@code block3-orchestration}（对话与结构化生成）、{@code block4-lesson-export}（AI 单块补丁）。</li>
 * </ul>
 */
package com.teacherai.contract.model;
