package com.dxh.Elearning.admin;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "account_actions", indexes = @Index(name = "idx_account_action_user_time", columnList = "user_id,created_at"))
@Getter @Setter @NoArgsConstructor
public class AccountAction {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false) private Long userId;
    @Column(nullable = false, length = 255) private String actor;
    @Column(nullable = false, length = 10) private String action;
    @Column(nullable = false, length = 500) private String reason;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
}
