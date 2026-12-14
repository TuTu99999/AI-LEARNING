package com.dxh.Elearning.admin;

import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.repo.*;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminOverviewServiceTest {
    final UserRepository users = mock(UserRepository.class);
    final ExamRepository exams = mock(ExamRepository.class);
    final QuestionRepository questions = mock(QuestionRepository.class);
    final UserExamRepository attempts = mock(UserExamRepository.class);
    final AccountActionRepository actions = mock(AccountActionRepository.class);
    final AdminOverviewService service = new AdminOverviewService(users, exams, questions, attempts, actions);
    @Test void aggregatesStoredCountsAndBatchesRecentUserNames() {
        when(users.count()).thenReturn(20L); when(users.countByAccountLockedTrue()).thenReturn(3L);
        when(users.countByAccountLockedFalseAndEnabledTrue()).thenReturn(15L);
        when(exams.count()).thenReturn(5L); when(questions.count()).thenReturn(600L); when(attempts.count()).thenReturn(30L);
        var event = new AccountAction(); event.setUserId(1L); event.setAction("LOCK"); event.setActor("admin"); event.setReason("Test"); event.setCreatedAt(Instant.now());
        when(actions.findTop8ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(event));
        var user = new User(); user.setId(1L); user.setUsername("learner"); when(users.findAllById(List.of(1L))).thenReturn(List.of(user));
        var result = service.overview(); assertEquals(20, result.totalUsers()); assertEquals(2, result.unverifiedUsers());
        assertEquals(5, result.totalExams()); assertEquals(600, result.totalQuestions()); assertEquals(30, result.totalAttempts());
        assertEquals("learner", result.recentActions().get(0).username()); assertNotNull(result.asOf());
        verify(users).findAllById(List.of(1L));
    }
    @Test void missingAccountsDoNotBreakAuditAndZeroCountsHaveNoFakeActivity() {
        var event = new AccountAction(); event.setUserId(99L); event.setCreatedAt(Instant.now());
        when(actions.findTop8ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of(event));
        var result = service.overview(); assertEquals(0, result.totalUsers()); assertEquals(0, result.unverifiedUsers());
        assertEquals("Tài khoản đã xóa", result.recentActions().get(0).username());
        when(actions.findTop8ByOrderByCreatedAtDescIdDesc()).thenReturn(List.of()); assertTrue(service.overview().recentActions().isEmpty());
    }
}
