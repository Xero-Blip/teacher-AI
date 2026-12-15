/**
 * 区块 2 · 本地向量索引与混合打分通道（RAG Index Layer）。
 *
 * <p>将“批量向量化 + 内存余弦相似度索引”（{@link com.teacherai.block2.index.VectorIndexService}）
 * 与“中文二元组/英文整词关键词通道”（{@link com.teacherai.block2.index.QueryTerms}）独立成层，
 * 与业务编排（{@code service}）和文档解析（{@code parser}）解耦，便于答辩时清晰讲解混合检索架构。</p>
 */
package com.teacherai.block2.index;
