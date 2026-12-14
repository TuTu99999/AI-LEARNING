package com.dxh.Elearning.notebook;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface NotebookRepository extends JpaRepository<NotebookItem, Long> {
    List<NotebookItem> findByUserIdOrderByTimeDesc(Long userId);
    Optional<NotebookItem> findByUserIdAndClientId(Long userId, String clientId);
}
