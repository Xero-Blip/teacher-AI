/**
 * 区块 2 · 后台异步解析工作器（有界线程池 {@code kb-parse-*} 驱动：解析 → 切片 → 向量化 → SSE 进度回报）。
 */
package com.teacherai.block2.worker;
