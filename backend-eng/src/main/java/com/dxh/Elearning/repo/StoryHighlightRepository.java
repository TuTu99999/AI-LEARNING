package com.dxh.Elearning.repo;

import com.dxh.Elearning.entity.StoryHighlight;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface StoryHighlightRepository extends JpaRepository<StoryHighlight, Long> {
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "card")
    List<StoryHighlight> findByUserIdAndStoryIdOrderByStartOffset(Long userId, Long storyId);
    Optional<StoryHighlight> findByIdAndUserId(Long id, Long userId);
}
