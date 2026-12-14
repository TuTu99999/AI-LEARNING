package com.dxh.Elearning.dictation;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="dictation_sessions", uniqueConstraints=@UniqueConstraint(columnNames={"user_id", "client_id"}))
@Getter @Setter @NoArgsConstructor
public class DictationSession {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="user_id", nullable=false) private Long userId;
    @Column(name="client_id", nullable=false, length=80) private String clientId;
    @Column(nullable=false, length=80) private String lessonId;
    @Column(columnDefinition="TEXT", nullable=false) private String payload;
    @Column(nullable=false) private long revision;
    @Column(nullable=false) private Instant updatedAt;
    @Version private Long version;
}
