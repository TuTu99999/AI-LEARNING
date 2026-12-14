package com.dxh.Elearning.notebook;

import com.dxh.Elearning.entity.*;
import com.dxh.Elearning.repo.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VocabularyNotebookTest {
    final UserVocabularyQuizRepository cards = mock(UserVocabularyQuizRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final VocabularyNotebook library = new VocabularyNotebook(cards, new ObjectMapper(), users);
    final User user = new User();
    final String content = "{\"schemaVersion\":1,\"term\":\"Began\",\"meaning\":\"đã bắt đầu\",\"example\":\"Rain began.\",\"explanation\":\"Past of begin\"}";
    @BeforeEach void setup() {
        user.setId(5L); when(users.findForAccountUpdate(5L)).thenReturn(Optional.of(user));
        when(cards.saveAndFlush(any())).thenAnswer(call -> { UserVocabularyQuiz c=call.getArgument(0); if(c.getId()==null)c.setId(42L); return c; });
    }
    UserVocabularyQuiz card(boolean active) {
        var c=new UserVocabularyQuiz(); c.setId(42L); c.setUser(user); c.setTerm("began"); c.setNormalizedTerm("began");
        c.setMeaning("đã bắt đầu"); c.setActive(active); c.setReviewCount(3); c.setReviewVersion(7);
        c.setNextReviewAt(Instant.parse("2027-01-01T00:00:00Z")); c.setIntervalDays(12); c.setEaseFactor(2.4); return c;
    }
    @Test void savingNotebookWordCreatesTheReviewCardWithoutScheduleInNotebook() throws Exception {
        var result=library.save(user,content);
        assertEquals("vocab-card:42",result.id()); assertEquals("VOCABULARY",result.type()); assertFalse(result.deleted());
        var json=new ObjectMapper().readTree(result.content());
        assertEquals("đã bắt đầu",json.path("meaning").asText()); assertFalse(json.has("nextReviewAt"));
        verify(cards).saveAndFlush(argThat(c -> c.isActive() && c.getUser().getId()==5L && c.getNormalizedTerm().equals("began")));
    }
    @Test void duplicateFromAnotherSourceKeepsTheSameIdMeaningAndReviewProgress() {
        var c=card(true); when(cards.findByUserIdAndNormalizedTerm(5L,"began")).thenReturn(Optional.of(c));
        library.save(user,content); assertEquals(3,c.getReviewCount()); assertEquals(7,c.getReviewVersion());
        assertEquals(12,c.getIntervalDays()); assertEquals(Instant.parse("2027-01-01T00:00:00Z"),c.getNextReviewAt());
    }
    @Test void deletionRemovesFromBothViewsAndInvalidatesStaleReview() {
        var c=card(true); when(cards.lockOwned(42L,5L)).thenReturn(Optional.of(c));
        var deleted=library.delete(5L,"vocab-card:42"); assertTrue(deleted.deleted()); assertEquals("",deleted.content());
        assertFalse(c.isActive()); assertEquals(8,c.getReviewVersion()); assertEquals(3,c.getReviewCount());
        when(cards.findByUserIdOrderByUpdatedAtDesc(5L)).thenReturn(List.of(c));
        assertTrue(library.list(5L,false).isEmpty()); assertEquals(1,library.list(5L,true).size());
    }
    @Test void resavingDeletedWordReactivatesItWithoutResettingProgress() {
        var c=card(false); when(cards.findByUserIdAndNormalizedTerm(5L,"began")).thenReturn(Optional.of(c));
        var result=library.save(user,content); assertFalse(result.deleted()); assertTrue(c.isActive());
        assertEquals(3,c.getReviewCount()); assertEquals(8,c.getReviewVersion());
    }
    @Test void otherUserCannotDeleteCard() {
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->library.delete(99L,"vocab-card:42"));
    }
    @Test void readOnlyLookupIsAbsentAndPayloadCannotAddSchedule() {
        var c=card(false); when(cards.findByUserIdOrderByUpdatedAtDesc(5L)).thenReturn(List.of(c));
        assertTrue(library.list(5L,false).isEmpty());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->library.save(user,content.replace("\"schemaVersion\":1","\"schemaVersion\":1,\"nextReviewAt\":\"bad\"")));
    }
}
