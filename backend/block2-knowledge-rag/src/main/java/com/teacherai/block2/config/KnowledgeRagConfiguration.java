package com.teacherai.block2.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/** 区块 2 基础设施装配：绑定 app.kb.* 参数并创建资料解析专用有界线程池（CallerRunsPolicy 背压）。 */
@Configuration
@ConditionalOnRealKnowledgeRag
@EnableConfigurationProperties(KnowledgeProperties.class)
public class KnowledgeRagConfiguration {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRagConfiguration.class);
    public static final String PARSE_EXECUTOR_BEAN = "materialParseExecutor";

    @Bean(name = PARSE_EXECUTOR_BEAN)
    public ThreadPoolTaskExecutor materialParseExecutor(KnowledgeProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(Math.max(1, properties.getParseCorePoolSize()));
        executor.setMaxPoolSize(Math.max(properties.getParseCorePoolSize(), properties.getParseMaxPoolSize()));
        executor.setQueueCapacity(Math.max(1, properties.getParseQueueCapacity()));
        executor.setKeepAliveSeconds(Math.max(1, properties.getParseKeepAliveSeconds()));
        executor.setThreadNamePrefix("kb-parse-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        log.info("Block2 解析线程池已初始化: core={}, max={}, queue={}",
                executor.getCorePoolSize(), executor.getMaxPoolSize(), properties.getParseQueueCapacity());
        return executor;
    }
}
