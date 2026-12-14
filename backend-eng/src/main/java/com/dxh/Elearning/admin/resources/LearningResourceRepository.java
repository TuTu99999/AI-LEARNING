package com.dxh.Elearning.admin.resources;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.*;
import java.util.List;

public interface LearningResourceRepository extends JpaRepository<LearningResource,String> {
    List<LearningResource> findByResourceTypeOrderByResourceId(String type);
    Page<LearningResource> findByResourceTypeAndArchivedAndSearchTextContainingIgnoreCase(String type, boolean archived, String search, Pageable page);
    List<LearningResource> findAllBySearchTextIsNull();
}
