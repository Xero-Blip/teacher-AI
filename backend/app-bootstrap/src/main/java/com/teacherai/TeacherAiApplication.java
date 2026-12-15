package com.teacherai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Teacher-AI 后端唯一启动与装配入口（聚合 {@code block1 ~ block5} 与 {@code common-contract}）。
 *
 * <p>各业务区块在 Maven 编译期仅依赖 {@code common-contract}，彼此物理隔离；
 * 运行期由本模块统一扫描 {@code com.teacherai} 并按 {@code teacherai.mock.*} 开关决定各区块加载真实实现或 Mock 实现。</p>
 */
@SpringBootApplication
public class TeacherAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(TeacherAiApplication.class, args);
    }
}
