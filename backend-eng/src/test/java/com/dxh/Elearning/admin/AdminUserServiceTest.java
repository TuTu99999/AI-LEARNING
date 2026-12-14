package com.dxh.Elearning.admin;

import com.dxh.Elearning.entity.Role;
import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.repo.UserRepository;
import org.junit.jupiter.api.*;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminUserServiceTest {
    final UserRepository users = mock(UserRepository.class);
    final AccountActionRepository actions = mock(AccountActionRepository.class);
    final AdminUserService service = new AdminUserService(users, actions);
    User target;
    @BeforeEach void setup() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("admin", "", List.of()));
        target = User.builder().username("learner").email("learner@example.invalid").enabled(true)
                .roles(Set.of(Role.builder().name("USER").build())).build(); target.setId(12L);
        when(users.findForAccountUpdate(12L)).thenReturn(Optional.of(target));
        when(users.findById(12L)).thenReturn(Optional.of(target));
    }
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    @Test void lockRevokesSessionsAndAuditsActorReasonWithoutDeletingData() {
        var result = service.setLock(12L, new AdminUserService.LockRequest(true, "  Spam  "));
        assertTrue(result.user().locked()); assertTrue(target.getEnabled()); assertEquals(1, target.getAuthVersion());
        verify(users).saveAndFlush(target);
        verify(actions).saveAndFlush(argThat(a -> a.getUserId() == 12L && a.getActor().equals("admin") && a.getReason().equals("Spam") && a.getAction().equals("LOCK") && a.getCreatedAt() != null));
        verify(users, never()).delete(any(User.class));
    }
    @Test void repeatedIdenticalStateDoesNotIncrementOrDuplicateHistory() {
        target.setAccountLocked(true); target.setAuthVersion(3);
        service.setLock(12L, new AdminUserService.LockRequest(true, "Retry"));
        assertEquals(3, target.getAuthVersion()); verify(actions, never()).saveAndFlush(any()); verify(users, never()).saveAndFlush(any());
    }
    @Test void unlockDoesNotVerifyEmailAndAgainInvalidatesOldSessions() {
        target.setEnabled(false); target.setAccountLocked(true); target.setAuthVersion(2);
        service.setLock(12L, new AdminUserService.LockRequest(false, "Resolved"));
        assertFalse(target.isAccountLocked()); assertFalse(target.getEnabled()); assertEquals(3, target.getAuthVersion());
        verify(actions).saveAndFlush(argThat(a -> a.getAction().equals("UNLOCK")));
    }
    @Test void adminAndSelfCannotBeChanged() {
        target.setRoles(Set.of(Role.builder().name("ADMIN").build()));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.setLock(12L, new AdminUserService.LockRequest(true, "x"))).getStatusCode().value());
        target.setRoles(Set.of()); target.setUsername("admin");
        assertThrows(ResponseStatusException.class, () -> service.setLock(12L, new AdminUserService.LockRequest(false, "x")));
        verify(users, never()).saveAndFlush(any());
    }
    @Test void requiresReasonAndRequestedState() {
        for (var request : List.of(new AdminUserService.LockRequest(true, " "), new AdminUserService.LockRequest(null, "Reason"), new AdminUserService.LockRequest(true, "x".repeat(501))))
            assertThrows(ResponseStatusException.class, () -> service.setLock(12L, request));
        verifyNoInteractions(users, actions);
    }
    @Test void missingUserReturns404() {
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.detail(99L)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.setLock(99L, new AdminUserService.LockRequest(true, "Reason"))).getStatusCode().value());
    }
    @Test void validatesPaginationSearchAndStatus() {
        assertThrows(ResponseStatusException.class, () -> service.list("", "ALL", 0, 20));
        assertThrows(ResponseStatusException.class, () -> service.list("", "ALL", 1, 101));
        assertThrows(ResponseStatusException.class, () -> service.list("x".repeat(101), "ALL", 1, 20));
        assertThrows(ResponseStatusException.class, () -> service.list("", "INVALID", 1, 20));
        verifyNoInteractions(users);
    }
    @Test void listReturnsSafeFieldsAndAccuratePagination() {
        target.setPassword("must-not-leak"); target.setTotpSecret("must-not-leak");
        when(users.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Pageable.class))).thenReturn(new PageImpl<>(List.of(target)));
        var result = service.list("learner", "ACTIVE", 1, 20);
        assertEquals(1, result.totalElements()); assertEquals("learner", result.items().get(0).username());
        assertFalse(result.items().get(0).toString().contains("must-not-leak"));
    }
    @Test void profileTimestampIncludesAnUnambiguousInstant() {
        var created = java.time.LocalDateTime.of(2026, 11, 28, 5, 8);
        target.setCreatedAt(created);
        assertEquals(created.atZone(java.time.ZoneId.systemDefault()).toInstant(), service.detail(12L).user().createdAt());
    }
}
