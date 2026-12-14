package com.dxh.Elearning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "user_vocabulary_quizzes",
        indexes = @jakarta.persistence.Index(name = "idx_user_quiz_due", columnList = "user_id,active,next_review_at"),
        uniqueConstraints = @UniqueConstraint(
                name = "uk_user_vocabulary_quiz_term",
                columnNames = {"user_id", "normalized_term"}
        )
)
@Getter
@Setter
@NoArgsConstructor
public class UserVocabularyQuiz extends AbstractEntity<Long> {
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;

    private java.time.Instant nextReviewAt;
    private java.time.Instant lastReviewedAt;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int reviewCount;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int correctStreak;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int intervalDays;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int reviewVersion;
    private String srsVersion;
    private String reviewState;
    private Integer learningStep;
    private Integer reviewRepetitions;
    private Double easeFactor;
    private Integer lapses;
    private String revealToken;
    private java.time.Instant revealedAt;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 80)
    private String term;

    @Column(name = "normalized_term", nullable = false, length = 80)
    private String normalizedTerm;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String meaning;

    private String pronunciation;

    @Column(name = "part_of_speech", length = 50)
    private String partOfSpeech;

    @Column(columnDefinition = "TEXT")
    private String example;

    @Column(name = "quiz_question", nullable = false, columnDefinition = "TEXT")
    private String quizQuestion;

    @Column(name = "option_one", nullable = false, columnDefinition = "TEXT")
    private String optionOne;

    @Column(name = "option_two", nullable = false, columnDefinition = "TEXT")
    private String optionTwo;

    @Column(name = "option_three", nullable = false, columnDefinition = "TEXT")
    private String optionThree;

    @Column(name = "option_four", nullable = false, columnDefinition = "TEXT")
    private String optionFour;

    @Column(name = "correct_answer", nullable = false, columnDefinition = "TEXT")
    private String correctAnswer;

    @Column(columnDefinition = "TEXT")
    private String explanation;

    @Column(name = "source_message", columnDefinition = "TEXT")
    private String sourceMessage;

    @Column(nullable = false)
    private Double confidence;
}
