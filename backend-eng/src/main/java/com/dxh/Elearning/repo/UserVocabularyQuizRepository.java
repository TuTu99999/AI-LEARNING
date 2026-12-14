package com.dxh.Elearning.repo;

import org.springframework.data.jpa.repository.Query;
import com.dxh.Elearning.entity.UserVocabularyQuiz;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserVocabularyQuizRepository extends JpaRepository<UserVocabularyQuiz, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from UserVocabularyQuiz q where q.id=:id and q.user.id=:userId")
    Optional<UserVocabularyQuiz> lockOwned(@org.springframework.data.repository.query.Param("id") Long id,
                                         @org.springframework.data.repository.query.Param("userId") Long userId);

    List<UserVocabularyQuiz> findByUserIdAndActiveTrueOrderByNextReviewAtAsc(Long userId);
    long countByUserIdAndActiveTrue(Long userId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<UserVocabularyQuiz> findByUserIdAndNormalizedTerm(Long userId, String normalizedTerm);

    List<UserVocabularyQuiz> findByUserIdOrderByUpdatedAtDesc(Long userId);

    long countByUserId(Long userId);
}
