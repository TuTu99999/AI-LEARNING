package com.dxh.Elearning.dto.response;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** One-based pages for web lists; legacy array endpoints remain compatible. */
public record PagedResult<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
    public static PageRequest request(int page, int size) {
        if (page < 1 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page >= 1, size between 1 and 100");
        }
        return PageRequest.of(page - 1, size);
    }

    public static <T> PagedResult<T> from(Page<T> result) {
        return new PagedResult<>(result.getContent(), result.getNumber() + 1, result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    public static <T> PagedResult<T> slice(List<T> rows, int page, int size) {
        request(page, size);
        int start = (int) Math.min((long) (page - 1) * size, rows.size());
        return new PagedResult<>(rows.subList(start, Math.min(start + size, rows.size())), page, size,
                rows.size(), (int) Math.ceil((double) rows.size() / size));
    }
}
