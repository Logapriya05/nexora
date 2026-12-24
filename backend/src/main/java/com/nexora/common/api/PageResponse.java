package com.nexora.common.api;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Stable pagination envelope, so clients never depend on Spring's internal Page JSON shape. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    /** Far beyond any real page, and small enough that page * size cannot overflow. */
    public static final int LAST_PAGE = 1_000_000;

    public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
