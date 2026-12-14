package com.dxh.Elearning.admin;

import com.dxh.Elearning.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Service @RequiredArgsConstructor
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminOverviewService {
    private final UserRepository users;
    private final ExamRepository exams;
    private final QuestionRepository questions;
    private final UserExamRepository attempts;
    private final AccountActionRepository actions;
    public record Activity(Long userId, String username, String actor, String action, String reason, Instant time) {}
    public record Overview(long totalUsers, long activeUsers, long lockedUsers, long unverifiedUsers,
                           long totalExams, long totalQuestions, long totalAttempts, List<Activity> recentActions, Instant asOf) {}

    @Transactional(readOnly = true)
    public Overview overview() {
        long total = users.count(), locked = users.countByAccountLockedTrue(), active = users.countByAccountLockedFalseAndEnabledTrue();
        var recent = actions.findTop8ByOrderByCreatedAtDescIdDesc();
        var names = users.findAllById(recent.stream().map(AccountAction::getUserId).distinct().toList()).stream()
                .collect(Collectors.toMap(u -> u.getId(), u -> u.getUsername()));
        return new Overview(total, active, locked, Math.max(0, total - locked - active), exams.count(), questions.count(), attempts.count(),
                recent.stream().map(a -> new Activity(a.getUserId(), names.getOrDefault(a.getUserId(), "Tài khoản đã xóa"),
                        a.getActor(), a.getAction(), a.getReason(), a.getCreatedAt())).toList(), Instant.now());
    }
}
