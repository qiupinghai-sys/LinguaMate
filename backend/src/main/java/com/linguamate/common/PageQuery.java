package com.linguamate.common;

import jakarta.validation.constraints.*;
import java.util.List;

public record PageQuery(@Min(1) Integer page, @Min(1) @Max(50) Integer size) {
    public PageQuery {
        if (page == null) page = 1;
        if (size == null) size = 20;
    }

    public long offset() { return ((long) page - 1) * size; }

    // Keep totals numeric even though boxed Long resource identifiers are strings.
    public record Result<T>(List<T> items, int page, int size, long total) {}

    public <T> Result<T> result(List<T> items, long total) {
        return new Result<>(List.copyOf(items), page, size, total);
    }
}
