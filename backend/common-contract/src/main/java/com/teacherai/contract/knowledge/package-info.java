/**
 * 本地知识库与证据检索（RAG）契约包。
 *
 * <ul>
 *   <li><b>提供方</b>：{@code block2-knowledge-rag}（实现 {@link com.teacherai.contract.knowledge.KnowledgeRetrievalService}）；</li>
 *   <li><b>调用方</b>：{@code block3-orchestration}（按绑定资料检索带锚点证据）、{@code block4-lesson-export}（可选校验引用 chunkId 真实性）。</li>
 * </ul>
 */
package com.teacherai.contract.knowledge;
