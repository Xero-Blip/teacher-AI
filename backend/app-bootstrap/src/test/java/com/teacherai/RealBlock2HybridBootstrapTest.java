package com.teacherai;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 混合联调装配验证（模拟演示模式与 M3 逐步关 Mock）：
 * 关闭 {@code teacherai.mock.block2-rag=false} 时，验证真实 Block2 RAG 流水线与其余区块 Mock 无缝协同启动。
 */
@SpringBootTest(properties = {
        "app.ai.mock=true",
        "teacherai.mock.block1-ai=true",
        "teacherai.mock.block2-rag=false"
})
@AutoConfigureMockMvc
class RealBlock2HybridBootstrapTest {

    @DynamicPropertySource
    static void registerTempStorage(DynamicPropertyRegistry registry) throws IOException {
        Path tempStorage = Files.createTempDirectory("teacherai-hybrid-storage-");
        tempStorage.toFile().deleteOnExit();
        registry.add("app.infra.storage-root", tempStorage::toString);
    }

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("关闭 Block2 Mock 后：真实解析检索与线程池激活、Mock Bean 零残留且统一 traceId 生效")
    void realBlock2ActivatesCleanlyInFullBootstrap() throws Exception {
        assertThat(applicationContext.containsBean("materialController")).isTrue();
        assertThat(applicationContext.containsBean("knowledgeRetrievalServiceImpl")).isTrue();
        assertThat(applicationContext.containsBean("vectorIndexService")).isTrue();
        assertThat(applicationContext.containsBean("materialParseExecutor")).isTrue();
        assertThat(applicationContext.containsBean("mockMaterialController")).isFalse();
        assertThat(applicationContext.containsBean("mockKnowledgeRetrievalService")).isFalse();

        mockMvc.perform(get("/api/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data.mockFlags.block2Rag").value(false));

        mockMvc.perform(get("/api/projects/proj-demo-001/materials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.traceId").isNotEmpty())
                .andExpect(jsonPath("$.data").isArray());
    }
}
