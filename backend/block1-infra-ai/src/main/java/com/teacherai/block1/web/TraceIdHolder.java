package com.teacherai.block1.web;

import com.teacherai.contract.common.IdGenerator;
import org.slf4j.MDC;

/** 基于 SLF4J MDC 的全链路 TraceId 持有器。 */
public final class TraceIdHolder {

    public static final String MDC_KEY = "traceId";
    public static final String HEADER_NAME = "X-Trace-Id";

    private TraceIdHolder() {
    }

    public static String newTraceId() {
        return IdGenerator.shortUuid(16);
    }

    public static String current() {
        String existing = MDC.get(MDC_KEY);
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        String generated = newTraceId();
        MDC.put(MDC_KEY, generated);
        return generated;
    }

    public static void set(String traceId) {
        MDC.put(MDC_KEY, traceId);
    }

    public static void clear() {
        MDC.remove(MDC_KEY);
    }
}
