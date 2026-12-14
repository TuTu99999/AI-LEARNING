package com.dxh.Elearning.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "story_highlights", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "story_id", "start_offset", "end_offset"}))
@Getter @Setter @NoArgsConstructor
public class StoryHighlight extends AbstractEntity<Long> {
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id")
    private User user;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "story_id")
    private Story story;
    @Column(name = "start_offset", nullable = false) private int startOffset;
    @Column(name = "end_offset", nullable = false) private int endOffset;
    @Column(nullable = false, length = 80) private String selectedText;
    @Column(nullable = false, columnDefinition = "TEXT") private String meaning;
    @Column(columnDefinition = "TEXT") private String explanation;
    @ManyToOne(fetch = FetchType.LAZY) private UserVocabularyQuiz card;
}
