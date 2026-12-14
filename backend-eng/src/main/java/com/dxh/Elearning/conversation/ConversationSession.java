package com.dxh.Elearning.conversation;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="conversation_sessions", indexes=@Index(columnList="userId,updatedAt"))
@Getter @Setter
public class ConversationSession {
    @Id @Column(length=36) private String id;
    @Column(nullable=false) private Long userId;
    @Column(nullable=false, length=30) private String scenarioId;
    @Lob @Column(columnDefinition="TEXT") private String scenarioSnapshot;
    @Column(nullable=false, length=10) private String level;
    @Column(nullable=false, length=16) private String status = "ACTIVE";
    @Lob @Column(nullable=false, columnDefinition="LONGTEXT") private String events = "[]";
    @Lob @Column(nullable=false, columnDefinition="TEXT") private String objectives = "[]";
    @Column(length=80) private String activeRequest;
    private Instant leaseUntil;
    @Column(nullable=false) private Instant createdAt;
    @Column(nullable=false) private Instant updatedAt;
    @Version private Long version;
}
