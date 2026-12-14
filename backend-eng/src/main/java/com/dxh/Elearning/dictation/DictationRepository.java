package com.dxh.Elearning.dictation;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;
import java.util.Optional;

public interface DictationRepository extends JpaRepository<DictationSession, Long> {
    boolean existsByLessonId(String lessonId);
    @org.springframework.data.jpa.repository.Query("select distinct s.lessonId from DictationSession s")
    List<String> findDistinctLessonIds();
    Optional<DictationSession> findByUserIdAndClientId(Long userId, String clientId);
    List<DictationSession> findByUserIdOrderByUpdatedAtDesc(Long userId, Pageable pageable);
}
