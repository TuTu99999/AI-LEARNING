package com.dxh.Elearning.repo;

import com.dxh.Elearning.entity.VocabularyReview;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

public interface VocabularyReviewRepository extends JpaRepository<VocabularyReview,Long> {
    @Query("select count(distinct r.card.id) from VocabularyReview r where r.card.user.id=:userId and r.reviewedAt>=:start and r.reviewedAt<:end")
    long countReviewedCards(@Param("userId") Long userId, @Param("start") Instant start, @Param("end") Instant end);
}
