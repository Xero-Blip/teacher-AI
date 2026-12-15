package com.teacherai.block1.project;

import com.teacherai.block1.system.InfraProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 演示备课项目初始化器：在应用就绪后按 {@code app.infra.seed-demo-project} 开关幂等写入默认演示项目。
 *
 * <p>从 {@link ProjectService} 中独立拆分出来，避免在 Service 的 {@code @PostConstruct} 中绕过 Spring 事务代理。</p>
 */
@Component
public class DemoProjectInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoProjectInitializer.class);

    private final ProjectService projectService;
    private final InfraProperties infraProperties;

    public DemoProjectInitializer(ProjectService projectService, InfraProperties infraProperties) {
        this.projectService = projectService;
        this.infraProperties = infraProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!infraProperties.isSeedDemoProject()) {
            return;
        }
        projectService.ensureDemoProject(infraProperties.getDefaultTeacherId());
        log.info("Ensured default demo project: {}", ProjectService.DEMO_PROJECT_ID);
    }
}
