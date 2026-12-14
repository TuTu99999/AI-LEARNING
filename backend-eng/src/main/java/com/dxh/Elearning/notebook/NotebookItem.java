package com.dxh.Elearning.notebook;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;

/** Notebook data belongs to the authenticated account, never to a supplied user id. */
@Entity @Table(name = "personal_notebook", uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "client_id"}))
@Getter @Setter
public class NotebookItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(name = "client_id", nullable = false, length = 80) private String clientId;
    @Column(nullable = false, length = 20) private String type;
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String content;
    @Column(nullable = false) private Instant time;
    @Column(nullable = false, columnDefinition = "boolean default false") private boolean deleted;
    @Version private Long version;
}
