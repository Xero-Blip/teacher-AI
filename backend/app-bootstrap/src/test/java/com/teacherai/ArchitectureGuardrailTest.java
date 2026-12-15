package com.teacherai;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import jakarta.persistence.metamodel.EntityType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 五区块架构守护测试（Architecture Guardrails）：
 * 将团队文档中的架构红线转化为可执行自动化测试，每次 {@code mvn test} 自动兜底，防止分组开发破坏边界。
 */
@SpringBootTest(properties = {
        "app.ai.mock=true",
        "teacherai.mock.block1-ai=true",
        "teacherai.mock.block2-rag=true"
})
class ArchitectureGuardrailTest {

    private static final Pattern BLOCK_IMPORT = Pattern.compile("^\\s*import\\s+(?:static\\s+)?com\\.teacherai\\.(block[1-5])\\.");

    private static final Map<String, String> MODULE_TO_BLOCK = Map.of(
            "block1-infra-ai", "block1",
            "block2-knowledge-rag", "block2",
            "block3-orchestration", "block3",
            "block4-lesson-export", "block4",
            "block5-code-sandbox", "block5"
    );

    private static final Map<String, String> BLOCK_TO_TABLE_PREFIX = Map.of(
            "block1", "sys_",
            "block2", "kb_",
            "block3", "chat_",
            "block4", "lesson_",
            "block5", "sandbox_"
    );

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    @DisplayName("红线 1：五区块业务源码严禁跨模块 import 其它区块内部类（必须仅通过 common-contract 通信）")
    void blocksNeverImportOtherBlocksInternals() throws IOException {
        Path backendRoot = resolveBackendRoot();
        List<String> violations = new ArrayList<>();

        for (Map.Entry<String, String> entry : MODULE_TO_BLOCK.entrySet()) {
            String module = entry.getKey();
            String ownBlock = entry.getValue();
            Path srcMain = backendRoot.resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(srcMain)) {
                continue;
            }
            for (Path javaFile : listJavaFiles(srcMain)) {
                List<String> lines = Files.readAllLines(javaFile);
                for (int i = 0; i < lines.size(); i++) {
                    Matcher matcher = BLOCK_IMPORT.matcher(lines.get(i));
                    if (matcher.find() && !ownBlock.equals(matcher.group(1))) {
                        violations.add(backendRoot.relativize(javaFile) + ":" + (i + 1) + " -> " + lines.get(i).trim());
                    }
                }
            }
        }

        // common-contract 也不允许反向依赖任何区块
        Path contractSrc = backendRoot.resolve("common-contract/src/main/java");
        for (Path javaFile : listJavaFiles(contractSrc)) {
            List<String> lines = Files.readAllLines(javaFile);
            for (int i = 0; i < lines.size(); i++) {
                if (BLOCK_IMPORT.matcher(lines.get(i)).find()) {
                    violations.add(backendRoot.relativize(javaFile) + ":" + (i + 1) + " -> " + lines.get(i).trim());
                }
            }
        }

        assertThat(violations)
                .as("检测到违反五区块物理隔离红线的跨模块 import")
                .isEmpty();
    }

    @Test
    @DisplayName("红线 2：各区块 JPA @Entity 表名必须严格遵循模块表前缀（sys_/kb_/chat_/lesson_/sandbox_）")
    void entitiesStrictlyObeyBlockTablePrefix() {
        List<String> violations = new ArrayList<>();

        for (EntityType<?> entityType : entityManagerFactory.getMetamodel().getEntities()) {
            Class<?> javaType = entityType.getJavaType();
            String pkg = javaType.getPackageName();
            String block = BLOCK_TO_TABLE_PREFIX.keySet().stream()
                    .filter(b -> pkg.startsWith("com.teacherai." + b + ".") || pkg.equals("com.teacherai." + b))
                    .findFirst()
                    .orElse(null);
            if (block == null) {
                continue;
            }
            Table table = javaType.getAnnotation(Table.class);
            String tableName = table == null ? "" : table.name();
            String requiredPrefix = BLOCK_TO_TABLE_PREFIX.get(block);
            if (!tableName.startsWith(requiredPrefix)) {
                violations.add(javaType.getName() + " 声明了越界表名: '" + tableName
                        + "'（应以 " + requiredPrefix + " 开头）");
            }
        }

        assertThat(entityManagerFactory.getMetamodel().getEntities()).isNotEmpty();
        assertThat(violations)
                .as("检测到违反数据库表前缀隔离红线的 JPA 实体")
                .isEmpty();
    }

    @Test
    @DisplayName("双模式隔离：默认 Mock 模式下（teacherai.mock.block2-rag=true）不加载 Block2 真实解析线程池与真实组件")
    void mockModeDoesNotInstantiateRealBlock2PipelineBeans() {
        assertThat(applicationContext.containsBean("mockMaterialController")).isTrue();
        assertThat(applicationContext.containsBean("mockKnowledgeRetrievalService")).isTrue();
        assertThat(applicationContext.containsBean("materialController")).isFalse();
        assertThat(applicationContext.containsBean("materialParseWorker")).isFalse();
        assertThat(applicationContext.containsBean("materialParseExecutor")).isFalse();
    }

    private Path resolveBackendRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("common-contract"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("common-contract"))) {
            return parent;
        }
        throw new IllegalStateException("无法定位 backend 根目录，当前目录: " + cwd);
    }

    private List<Path> listJavaFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java"))
                    .toList();
        }
    }
}
