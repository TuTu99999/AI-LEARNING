package com.dxh.Elearning.notebook;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.learning.ReviewService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NotebookServiceTest {
    private final NotebookRepository repository = mock(NotebookRepository.class);
    private final ReviewService users = mock(ReviewService.class);
    private final VocabularyNotebook vocabulary = mock(VocabularyNotebook.class);
    private final NotebookService service = new NotebookService(repository, users, vocabulary);
    private static final String CONTENT = "{\"schemaVersion\":1,\"text\":\"My goal\"}";
    @BeforeEach void setup() {
        var user = new User(); user.setId(42L); when(users.currentUser()).thenReturn(user);
        when(repository.saveAndFlush(any())).thenAnswer(call -> {
            NotebookItem item = call.getArgument(0); item.setVersion(item.getVersion() == null ? 0 : item.getVersion() + 1); return item;
        });
    }
    private NotebookItem existing() {
        var item = new NotebookItem(); item.setClientId("abc"); item.setUserId(42L); item.setType("NOTE"); item.setTitle("Goal"); item.setContent(CONTENT); item.setVersion(3L); item.setTime(Instant.now());
        when(repository.findByUserIdAndClientId(42L, "abc")).thenReturn(Optional.of(item)); return item;
    }
    @Test void createsWithAuthenticatedOwnerAndServerTime() {
        var result = service.save(new NotebookService.Upload("abc", "NOTE", "Goal", CONTENT, 0));
        assertEquals(1, result.version()); assertNotNull(result.time());
        verify(repository).findByUserIdAndClientId(42L, "abc");
        verify(repository).saveAndFlush(argThat(value -> value.getUserId() == 42L));
    }
    @Test void responseLostRetryIsIdempotent() {
        existing(); var result = service.save(new NotebookService.Upload("abc", "NOTE", "Goal", CONTENT, 0));
        assertEquals(4, result.version()); verify(repository, never()).saveAndFlush(any());
    }
    @Test void rejectsStaleDeviceWithoutChangingData() {
        var item = existing();
        var error = assertThrows(ResponseStatusException.class, () -> service.save(new NotebookService.Upload("abc", "NOTE", "Changed", CONTENT, 2)));
        assertEquals(409, error.getStatusCode().value()); assertEquals("Goal", item.getTitle());
        verify(repository, never()).saveAndFlush(any());
    }
    @Test void acceptsCurrentVersionAndIncrements() {
        existing(); assertEquals(5, service.save(new NotebookService.Upload("abc", "NOTE", "Changed", CONTENT, 4)).version());
    }
    @Test void missingItemWithRemoteVersionDoesNotResurrectWrongData() {
        assertThrows(ResponseStatusException.class, () -> service.save(new NotebookService.Upload("abc", "NOTE", "Goal", CONTENT, 3)));
    }
    @Test void downloadIsOwnerScoped() {
        when(repository.findByUserIdOrderByTimeDesc(42L)).thenReturn(List.of()); assertEquals(List.of(), service.download());
        verify(repository).findByUserIdOrderByTimeDesc(42L);
    }
    @Test void rejectsInvalidContentAndReviewSchedule() {
        for (var value : List.of("not json", "[]", "{\"schemaVersion\":2,\"text\":\"x\"}", "{\"schemaVersion\":1,\"text\":\"x\",\"nextReviewAt\":\"tomorrow\"}")) {
            assertThrows(ResponseStatusException.class, () -> service.save(new NotebookService.Upload("abc", "NOTE", "Goal", value, 0)));
        }
        verifyNoInteractions(repository);
    }
    @Test void validatesHighlightOffsetsAndVocabularyShape() {
        assertThrows(ResponseStatusException.class, () -> NotebookContentValidator.validate("HIGHLIGHT", "{\"schemaVersion\":1,\"storyId\":1,\"storyTitle\":\"Story\",\"ranges\":[{\"start\":3,\"end\":2,\"selectedText\":\"a\"}]}"));
        assertThrows(ResponseStatusException.class, () -> NotebookContentValidator.validate("VOCABULARY", "{\"schemaVersion\":1,\"term\":\"word\"}"));
        assertDoesNotThrow(() -> NotebookContentValidator.validate("VOCABULARY", "{\"schemaVersion\":1,\"term\":\"word\",\"meaning\":\"từ\",\"example\":\"A word\",\"explanation\":\"\"}"));
    }
    @Test void deletionClearsContentAndKeepsOnlyAnOwnerScopedMarker() {
        var item = existing();
        var result = service.delete("abc");
        assertTrue(result.deleted()); assertEquals("", item.getContent()); assertEquals("", item.getTitle());
        assertEquals(5, result.version());
        verify(repository).findByUserIdAndClientId(42L, "abc");
    }
    @Test void deletingTwiceIsIdempotent() {
        var item = existing(); item.setDeleted(true); item.setTitle(""); item.setContent("");
        assertTrue(service.delete("abc").deleted());
        verify(repository, never()).saveAndFlush(any());
    }
    @Test void staleUploadCannotBringDeletedContentBack() {
        var item = existing(); item.setDeleted(true); item.setTitle(""); item.setContent("");
        assertThrows(ResponseStatusException.class, () -> service.save(new NotebookService.Upload("abc", "NOTE", "Goal", CONTENT, 3)));
        assertTrue(item.isDeleted()); assertEquals("", item.getContent());
    }
    @Test void explicitNewSaveWithCurrentDeletionVersionCanRestoreItem() {
        var item = existing(); item.setDeleted(true); item.setTitle(""); item.setContent("");
        assertFalse(service.save(new NotebookService.Upload("abc", "NOTE", "New note", CONTENT, 4)).deleted());
    }
    @Test void deleteMissingIdCreatesMarkerForThisOwnerOnly() {
        var result = service.delete("local-id");
        assertTrue(result.deleted()); assertEquals(1, result.version());
        verify(repository).saveAndFlush(argThat(item -> item.getUserId() == 42L && item.getClientId().equals("local-id")));
    }
    @Test void downloadHidesDeletedItemsUnlessClientRequestsMarkers() {
        var item = existing(); item.setDeleted(true);
        when(repository.findByUserIdOrderByTimeDesc(42L)).thenReturn(List.of(item));
        assertTrue(service.download().isEmpty());
        assertTrue(service.download(true).get(0).deleted());
    }
    @Test void invalidDeleteIdsAreRejected() {
        assertThrows(ResponseStatusException.class, () -> service.delete("../other"));
        verifyNoInteractions(repository);
    }
}
