package com.dxh.Elearning.dictation;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.learning.ReviewService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DictationServiceTest {
    DictationRepository rows = mock(DictationRepository.class);
    ReviewService users = mock(ReviewService.class);
    DictationService service;
    DictationCatalog catalog;
    @BeforeEach void setup() throws Exception {
        var mapper = new ObjectMapper().findAndRegisterModules(); catalog = new DictationCatalog(mapper);
        service = new DictationService(rows, catalog, users, mapper);
        var user = new User(); user.setId(42L); when(users.currentUser()).thenReturn(user);
        when(rows.findByUserIdAndClientId(anyLong(), anyString())).thenReturn(Optional.empty());
        when(rows.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }
    private DictationService.Snapshot snapshot(long revision) {
        var answers = catalog.lesson("easy-morning").sentences().stream().map(DictationCatalog.Sentence::text).toList();
        return new DictationService.Snapshot("easy-morning", answers, Collections.nCopies(5, true), Collections.nCopies(5, ""), Collections.nCopies(5, true), 4, revision);
    }
    @Test void savedScoresAreComputedFromContentAndFirstAttemptIsNotOverwrittenByRevealing() {
        var result = service.save("test-id", snapshot(1));
        assertEquals(100, result.currentAccuracy()); assertEquals(0, result.firstAccuracy()); assertTrue(result.completed());
        verify(rows).findByUserIdAndClientId(42L, "test-id");
        verify(rows).saveAndFlush(argThat(row -> row.getUserId() == 42L && row.getRevision() == 1));
    }
    @Test void wrongSentenceCountsAndPathTraversalAreRejected() {
        assertThrows(ResponseStatusException.class, () -> service.save("../abc", snapshot(1)));
        var invalid = new DictationService.Snapshot("easy-morning", List.of("x"), List.of(true), List.of("x"), List.of(false), 0, 1);
        assertThrows(ResponseStatusException.class, () -> service.save("valid-id", invalid));
        verify(rows, never()).saveAndFlush(any());
    }
    @Test void lowerRevisionCannotOverwriteAnExistingSession() throws Exception {
        var existing = new DictationSession(); existing.setId(1L); existing.setLessonId("easy-morning"); existing.setRevision(3); existing.setPayload("{}");
        when(rows.findByUserIdAndClientId(42L,"same-id")).thenReturn(Optional.of(existing));
        var error = assertThrows(ResponseStatusException.class, () -> service.save("same-id", snapshot(2)));
        assertEquals(409, error.getStatusCode().value()); verify(rows, never()).saveAndFlush(any());
    }
}
