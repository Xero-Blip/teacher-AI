package com.teacherai.block2.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 区块 2 真实知识库流水线激活条件组合注解。
 *
 * <p>仅当 {@code teacherai.mock.block2-rag=false} 时装配真实控制器、异步解析线程池、
 * 文件存储、解析器与本地向量索引，确保 Mock 模式下零多余线程与零本地目录副作用。</p>
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(name = "teacherai.mock.block2-rag", havingValue = "false")
public @interface ConditionalOnRealKnowledgeRag {
}
