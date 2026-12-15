package com.teacherai.contract.common;

import java.util.List;

/** 通用分页响应包装体。 */
public record PageResult<T>(
        List<T> items,
        long total,
        int page,
        int size
) {}
