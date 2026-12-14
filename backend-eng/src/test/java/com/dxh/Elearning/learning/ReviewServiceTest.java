package com.dxh.Elearning.learning;

import com.dxh.Elearning.entity.*;
import com.dxh.Elearning.exception.AppException;
import com.dxh.Elearning.repo.*;
import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import java.time.*;
import java.util.*;
import static com.dxh.Elearning.learning.LearningModels.*;
import static com.dxh.Elearning.learning.ReviewScheduler.Rating.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReviewServiceTest {
    private final UserRepository users=mock(UserRepository.class);
    private final UserVocabularyQuizRepository cards=mock(UserVocabularyQuizRepository.class);
    private final VocabularyReviewRepository history=mock(VocabularyReviewRepository.class);
    private final Instant now=Instant.parse("2026-11-24T00:00:00Z");
    private ReviewService service;
    private UserVocabularyQuiz card;
    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("alice","",List.of()));
        User user=new User(); user.setId(1L); when(users.findByUsername("alice")).thenReturn(Optional.of(user));
        card=new UserVocabularyQuiz(); card.setId(7L); card.setUser(user); card.setActive(true); card.setCorrectAnswer("B"); card.setMeaning("nghĩa");
        card.setOptionOne("A"); card.setOptionTwo("B"); card.setOptionThree("C"); card.setOptionFour("D");
        when(cards.lockOwned(7L,1L)).thenReturn(Optional.of(card));
        when(cards.findByUserIdAndActiveTrueOrderByNextReviewAtAsc(1L)).thenReturn(List.of(card));
        service=at(now);
    }
    private ReviewService at(Instant time) { return new ReviewService(users,cards,history,Clock.fixed(time,ZoneOffset.UTC)); }
    @AfterEach void cleanup() { SecurityContextHolder.clearContext(); }

    @Test void revealingDoesNotAdvanceScheduleAndRepeatedRevealReusesAttempt() {
        var reveal=service.reveal(7L,new RevealRequest(0));
        assertEquals("nghĩa",reveal.meaning()); assertEquals(4,reveal.ratings().size());
        assertEquals(reveal.attemptToken(),service.reveal(7L,new RevealRequest(0)).attemptToken());
        assertEquals(0,card.getReviewCount()); assertNull(card.getNextReviewAt());
        verify(history,never()).save(any());
    }
    @Test void learnerMustRevealBeforeRating() {
        assertThrows(AppException.class,()->service.rate(7L,new RatingRequest(0,"forged",EASY)));
        assertEquals(0,card.getReviewVersion()); verify(history,never()).save(any());
    }
    @Test void goodCompletesLearningStepsBeforeLongTermReview() {
        var reveal=service.reveal(7L,new RevealRequest(0));
        var result=service.rate(7L,new RatingRequest(0,reveal.attemptToken(),GOOD));
        assertEquals(now.plusSeconds(600),result.nextReviewAt()); assertEquals("LEARNING",result.state());
        assertEquals(1,card.getReviewVersion()); assertNull(card.getRevealToken());
        assertThrows(AppException.class,()->service.rate(7L,new RatingRequest(0,reveal.attemptToken(),GOOD)));
        var next=at(now.plusSeconds(601)); var second=next.reveal(7L,new RevealRequest(1));
        var graduated=next.rate(7L,new RatingRequest(1,second.attemptToken(),GOOD));
        assertEquals("REVIEW",graduated.state()); assertEquals(86400,graduated.delaySeconds());
        verify(history,times(2)).save(any(VocabularyReview.class));
    }
    @Test void expiredAndCrossAccountAttemptsAreRejected() {
        var reveal=service.reveal(7L,new RevealRequest(0));
        assertThrows(AppException.class,()->at(now.plusSeconds(1801)).rate(7L,new RatingRequest(0,reveal.attemptToken(),GOOD)));
        when(cards.lockOwned(7L,1L)).thenReturn(Optional.empty());
        assertThrows(AppException.class,()->service.reveal(7L,new RevealRequest(0)));
        assertThrows(AppException.class,()->service.rate(7L,new RatingRequest(0,reveal.attemptToken(),GOOD)));
        assertEquals(0,card.getReviewCount());
    }
    @Test void earlyOrInactiveCardsCannotBeReviewed() {
        card.setNextReviewAt(now.plusSeconds(3600));
        assertThrows(AppException.class,()->service.reveal(7L,new RevealRequest(0)));
        card.setNextReviewAt(null); card.setActive(false);
        assertThrows(AppException.class,()->service.reveal(7L,new RevealRequest(0)));
    }
    @Test void savingOrMigratingAnExistingCardNeverResetsItsDueDate() {
        card.setReviewCount(5); card.setCorrectStreak(3); card.setIntervalDays(15); card.setNextReviewAt(now.plusSeconds(9000));
        var result=service.activate(7L);
        assertEquals(now.plusSeconds(9000),result.nextReviewAt()); assertEquals(5,result.reviewCount());
        assertEquals("REVIEW",result.state()); assertEquals(3,card.getReviewRepetitions());
    }
    @Test void compatibilityQuizUsesTheSameSchedulerAndServerChecksItsAnswer() {
        assertThrows(AppException.class,()->service.answer(7L,new ReviewRequest("forged",0)));
        var result=service.answer(7L,new ReviewRequest("A",0));
        assertFalse(result.correct()); assertEquals(now.plusSeconds(60),result.nextReviewAt());
        assertEquals(1,card.getReviewCount());
    }
}
