package com.dxh.Elearning.learning;

import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;

public final class LearningModels {
    private LearningModels() {}
    public record LookupRequest(@NotNull Long storyId, @PositiveOrZero int startOffset, @Positive int endOffset,
                                @NotBlank @Size(max=80) String selectedText) {}
    public record ReviewRequest(@NotBlank @Size(max=2000) String selectedAnswer, @PositiveOrZero int reviewVersion) {}
    public record Card(Long id, String term, String question, List<String> options, int reviewVersion, Instant nextReviewAt,
                       int reviewCount, String pronunciation, String partOfSpeech, String example, String state, String algorithm) {}
    public record Summary(long total, long due, Instant nextReviewAt, long reviewedToday, Instant serverTime) {}
    public record RevealRequest(@PositiveOrZero int reviewVersion) {}
    public record RatingRequest(@PositiveOrZero int reviewVersion, @NotBlank @Size(max=36) String attemptToken,
                                @NotNull ReviewScheduler.Rating rating) {}
    public record RatingOption(ReviewScheduler.Rating rating, long delaySeconds, Instant nextReviewAt) {}
    public record RevealedCard(Long id, int reviewVersion, String attemptToken, String meaning, String explanation,
                               String pronunciation, String partOfSpeech, String example, List<RatingOption> ratings, Instant expiresAt) {}
    public record ReviewOutcome(Long id, ReviewScheduler.Rating rating, String state, Instant nextReviewAt,
                                long delaySeconds, int reviewVersion, Summary summary) {}
    public record ReviewResult(boolean correct, String correctAnswer, String meaning, String explanation, Instant nextReviewAt, int intervalDays, int reviewVersion) {}
    public record Highlight(Long id, Long storyId, int startOffset, int endOffset, String selectedText,
                            String meaning, String explanation, Long cardId, boolean savedForReview) {}
}
