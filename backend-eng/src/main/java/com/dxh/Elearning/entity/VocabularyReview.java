package com.dxh.Elearning.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name="vocabulary_reviews", uniqueConstraints=@UniqueConstraint(columnNames={"card_id","review_version"}),
    indexes=@Index(name="idx_vocabulary_review_time", columnList="reviewed_at"))
@Getter @Setter @NoArgsConstructor
public class VocabularyReview extends AbstractEntity<Long> {
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="card_id", nullable=false)
    private UserVocabularyQuiz card;
    @Column(nullable=false) private int reviewVersion;
    @Column(nullable=false) private String rating;
    @Column(nullable=false) private Instant reviewedAt;
    @Column(nullable=false) private String previousState;
    @Column(nullable=false) private String nextState;
    @Column(nullable=false) private long delaySeconds;
    @Column(nullable=false) private double easeBefore;
    @Column(nullable=false) private double easeAfter;
}
