package com.dxh.Elearning.learning;

import com.dxh.Elearning.exception.AppException;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static com.dxh.Elearning.learning.ReviewScheduler.*;
import static org.junit.jupiter.api.Assertions.*;

class ReviewSchedulerTest {
    private final Instant now = Instant.parse("2026-11-24T00:00:00Z");
    private final State fresh = new State(Phase.LEARNING,0,0,0,2.5,0);

    @Test void newCardHasFourMemorySensitiveChoices() {
        assertEquals(60,next(fresh,Rating.AGAIN,now).delaySeconds());
        assertEquals(300,next(fresh,Rating.HARD,now).delaySeconds());
        assertEquals(600,next(fresh,Rating.GOOD,now).delaySeconds());
        assertEquals(4*86400,next(fresh,Rating.EASY,now).delaySeconds());
    }
    @Test void goldenGoodTraceLearnsThenSpreadsReviews() {
        State state=fresh;
        long[] expected={600,86400,6*86400,15*86400,38*86400,95*86400,238*86400,365*86400};
        for(long seconds:expected) {
            var result=next(state,Rating.GOOD,now);
            assertEquals(seconds,result.delaySeconds());
            assertEquals(now.plusSeconds(seconds),result.dueAt());
            state=result.state();
        }
    }
    @Test void hardRepeatsLearningStepAndAgainRestartsIt() {
        var step=next(fresh,Rating.GOOD,now).state();
        assertEquals(1,step.step());
        assertEquals(1,next(step,Rating.HARD,now).state().step());
        assertEquals(600,next(step,Rating.HARD,now).delaySeconds());
        assertEquals(0,next(step,Rating.AGAIN,now).state().step());
        assertEquals(2.5,next(step,Rating.AGAIN,now).state().ease());
    }
    @Test void reviewFailureRelearnsWithoutRepeatedlyInflatingLapseCount() {
        var reviewed=new State(Phase.REVIEW,0,3,15,2.5,0);
        var failed=next(reviewed,Rating.AGAIN,now);
        assertEquals(Phase.RELEARNING,failed.state().phase());
        assertEquals(1,failed.state().lapses());
        assertEquals(1.96,failed.state().ease());
        var repeated=next(failed.state(),Rating.AGAIN,now);
        assertEquals(1,repeated.state().lapses());
        assertEquals(1.96,repeated.state().ease());
        var learning=next(repeated.state(),Rating.GOOD,now);
        assertEquals(600,learning.delaySeconds());
        assertEquals(86400,next(learning.state(),Rating.GOOD,now).delaySeconds());
    }
    @Test void recallRatingsAdjustEaseAndIntervalsInOrder() {
        var reviewed=new State(Phase.REVIEW,0,2,6,2.5,0);
        var hard=next(reviewed,Rating.HARD,now); var good=next(reviewed,Rating.GOOD,now); var easy=next(reviewed,Rating.EASY,now);
        assertEquals(8,hard.state().intervalDays()); assertEquals(15,good.state().intervalDays()); assertEquals(20,easy.state().intervalDays());
        assertEquals(2.36,hard.state().ease()); assertEquals(2.5,good.state().ease()); assertEquals(2.6,easy.state().ease());
    }
    @Test void difficultyAndMaximumIntervalStayBounded() {
        var hard=new State(Phase.REVIEW,0,10,365,1.3,9);
        assertEquals(1.3,next(hard,Rating.AGAIN,now).state().ease());
        for(var rating: new Rating[]{Rating.HARD,Rating.GOOD,Rating.EASY}) assertEquals(365,next(hard,rating,now).state().intervalDays());
    }
    @Test void selectionMustMatchStoryButMayShareWordsWithAnotherLookup() {
        ReadingLearningService.validateSelection("Rain began here.",new LearningModels.LookupRequest(1L,0,10,"Rain began"));
        assertThrows(AppException.class,()->ReadingLearningService.validateSelection("Hello",new LearningModels.LookupRequest(1L,0,99,"Hello")));
        assertThrows(AppException.class,()->ReadingLearningService.validateSelection("Hello",new LearningModels.LookupRequest(1L,0,5,"world")));
    }
}
