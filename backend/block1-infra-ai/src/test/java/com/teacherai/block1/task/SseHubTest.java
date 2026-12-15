package com.teacherai.block1.task;

import com.teacherai.block1.system.InfraProperties;
import com.teacherai.contract.common.BusinessException;
import com.teacherai.contract.common.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** SseHub 并发连接上限原子校验与关闭回收单元测试。 */
class SseHubTest {

    @Test
    void enforcesMaxConnectionsAtomicallyAndCleansUpOnShutdown() {
        InfraProperties props = new InfraProperties();
        props.setSseMaxConnections(3);
        props.setSseTimeoutMs(60_000L);

        SseHub hub = new SseHub(props);
        List<SseEmitter> emitters = new ArrayList<>();
        emitters.add(hub.subscribe("proj-1"));
        emitters.add(hub.subscribe("proj-1"));
        emitters.add(hub.subscribe("proj-2"));

        assertThat(hub.getActiveConnectionCount()).isEqualTo(3);
        assertThat(hub.getProjectConnectionCount("proj-1")).isEqualTo(2);
        assertThat(hub.getProjectConnectionCount("proj-2")).isEqualTo(1);

        assertThatThrownBy(() -> hub.subscribe("proj-2"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.SANDBOX_CAPACITY_FULL);

        assertThat(hub.getActiveConnectionCount()).isEqualTo(3);

        hub.shutdown();
        assertThat(hub.getActiveConnectionCount()).isZero();
        assertThat(hub.getProjectConnectionCount("proj-1")).isZero();
        assertThat(emitters).hasSize(3);
    }
}
