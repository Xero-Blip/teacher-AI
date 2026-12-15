package com.teacherai.block1.web;

import com.teacherai.contract.common.ApiResponse;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 跨区块统一 TraceId 注入切面。
 *
 * <p>设计动机：在五区块物理隔离架构下，区块 2~5 严禁 import 区块 1 的 {@link TraceIdHolder}。
 * 过去各控制器要么手工读取 MDC、要么直接省略 traceId（导致接口返回 {@code traceId: null}）。
 * 通过本切面在 JSON 序列化前统一回填当前请求的 {@code traceId}，全部 5 个区块的控制器只需调用
 * {@code ApiResponse.ok(data)}，即可无感获得全链路追踪能力。</p>
 */
@RestControllerAdvice
public class ApiResponseTraceAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        Class<?> rawType = returnType.getParameterType();
        return ApiResponse.class.isAssignableFrom(rawType) || ResponseEntity.class.isAssignableFrom(rawType);
    }

    @Override
    public Object beforeBodyWrite(Object body,
                                  MethodParameter returnType,
                                  MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (body instanceof ApiResponse<?> apiResponse
                && (apiResponse.traceId() == null || apiResponse.traceId().isBlank())) {
            return new ApiResponse<>(
                    apiResponse.code(),
                    apiResponse.message(),
                    apiResponse.data(),
                    TraceIdHolder.current(),
                    apiResponse.timestamp()
            );
        }
        return body;
    }
}
