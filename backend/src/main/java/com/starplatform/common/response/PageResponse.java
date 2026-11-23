package com.starplatform.common.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Standard paginated payload matching STAR-API-001 Section 27.3.
 */
public record PageResponse<T>(
        List<T> items,
        PaginationMetadata pagination
) {

    public record PaginationMetadata(
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {
    }

    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                new PaginationMetadata(
                        page.getNumber(),
                        page.getSize(),
                        page.getTotalElements(),
                        page.getTotalPages()
                )
        );
    }
}
