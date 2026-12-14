package com.dxh.Elearning.pagination;

import com.dxh.Elearning.dto.response.PagedResult;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PagedResultTest {
    @Test void boundsAndHugePagesAreSafe() {
        var result = PagedResult.slice(List.of(1, 2, 3), Integer.MAX_VALUE, 100);
        assertTrue(result.items().isEmpty());
        assertEquals(3, result.totalElements());
        assertEquals(1, result.totalPages());
        for (int[] pair : new int[][]{{0, 20}, {-1, 20}, {1, 0}, {1, 101}}) {
            var error = assertThrows(ResponseStatusException.class, () -> PagedResult.request(pair[0], pair[1]));
            assertEquals(400, error.getStatusCode().value());
        }
    }

    @Test void pagesNeitherDropNorDuplicateItems() {
        var rows = List.of(1, 2, 3, 4, 5);
        assertEquals(List.of(1, 2), PagedResult.slice(rows, 1, 2).items());
        assertEquals(List.of(3, 4), PagedResult.slice(rows, 2, 2).items());
        assertEquals(List.of(5), PagedResult.slice(rows, 3, 2).items());
        assertEquals(3, PagedResult.slice(rows, 3, 2).totalPages());
        assertTrue(PagedResult.slice(List.of(), 1, 20).items().isEmpty());
    }
}
