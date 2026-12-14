package com.dxh.Elearning.repo;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.dxh.Elearning.entity.Vocabulary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface VocabularyRepository extends JpaRepository<Vocabulary, Long> {
    interface TopicCount {
        String getTitle();
        Long getWordCount();
    }

    @Query("select v.topic as title, count(v) as wordCount from Vocabulary v group by v.topic order by v.topic")
    List<TopicCount> countTopics();
    @Query("select v from Vocabulary v where v.topic = :topic and " +
            "(lower(v.word) like lower(:pattern) escape '\\' or lower(v.meaning) like lower(:pattern) escape '\\')")
    Page<Vocabulary> searchPage(String topic, String pattern,
            Pageable pageable);
    List<Vocabulary> findByTopic(String topic);
    
    @Query("SELECT DISTINCT v.topic FROM Vocabulary v")
    List<String> findAllDistinctTopics();
}
