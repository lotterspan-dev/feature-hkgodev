package com.shopflow.order.domain;

import java.util.List;
import java.util.function.Function;

/** Một trang kết quả (6.5): page từ 0. */
public record PageResult<T>(List<T> content, int page, int size, long totalElements) {

    public PageResult {
        content = List.copyOf(content);
    }

    public <R> PageResult<R> map(Function<T, R> mapper) {
        return new PageResult<>(content.stream().map(mapper).toList(), page, size, totalElements);
    }
}
