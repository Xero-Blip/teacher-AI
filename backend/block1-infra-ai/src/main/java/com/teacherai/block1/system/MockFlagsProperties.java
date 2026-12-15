package com.teacherai.block1.system;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 五区块并行联调 Mock 开关的强类型配置映射（前缀 {@code teacherai.mock}）。
 *
 * <p>M3 联调关闭顺序：{@code block1-ai -> block2-rag / block4-lesson -> block3-chat -> block5-runtime}。</p>
 */
@ConfigurationProperties(prefix = "teacherai.mock")
public class MockFlagsProperties {

    private boolean block1Ai = true;
    private boolean block2Rag = true;
    private boolean block3Chat = true;
    private boolean block4Lesson = true;
    private boolean block4Code = true;
    private boolean block5Runtime = true;

    public boolean isBlock1Ai() {
        return block1Ai;
    }

    public void setBlock1Ai(boolean block1Ai) {
        this.block1Ai = block1Ai;
    }

    public boolean isBlock2Rag() {
        return block2Rag;
    }

    public void setBlock2Rag(boolean block2Rag) {
        this.block2Rag = block2Rag;
    }

    public boolean isBlock3Chat() {
        return block3Chat;
    }

    public void setBlock3Chat(boolean block3Chat) {
        this.block3Chat = block3Chat;
    }

    public boolean isBlock4Lesson() {
        return block4Lesson;
    }

    public void setBlock4Lesson(boolean block4Lesson) {
        this.block4Lesson = block4Lesson;
    }

    public boolean isBlock4Code() {
        return block4Code;
    }

    public void setBlock4Code(boolean block4Code) {
        this.block4Code = block4Code;
    }

    public boolean isBlock5Runtime() {
        return block5Runtime;
    }

    public void setBlock5Runtime(boolean block5Runtime) {
        this.block5Runtime = block5Runtime;
    }
}
