package org.techkinglabs.dto;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Stable page envelope for list endpoints. Deliberately not Spring's
 * {@code Page} JSON, whose shape is an implementation detail.
 */
public record PageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
