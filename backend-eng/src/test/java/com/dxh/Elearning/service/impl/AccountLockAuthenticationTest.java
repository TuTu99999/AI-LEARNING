package com.dxh.Elearning.service.impl;

import com.dxh.Elearning.dto.request.*;
import com.dxh.Elearning.entity.Role;
import com.dxh.Elearning.entity.User;
import com.dxh.Elearning.exception.AppException;
import com.dxh.Elearning.exception.ErrorCode;
import com.dxh.Elearning.repo.*;
import com.dxh.Elearning.service.*;
import com.dxh.Elearning.service.interfac.TwoFactorService;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountLockAuthenticationTest {
    final UserRepository users = mock(UserRepository.class);
    final PasswordEncoder passwords = mock(PasswordEncoder.class);
    final TokenBlacklistService blacklist = mock(TokenBlacklistService.class);
    final TwoFactorService twoFactor = mock(TwoFactorService.class);
    final AuthenticationServiceImpl service = new AuthenticationServiceImpl(users, mock(RoleRepository.class), passwords,
            mock(LoginAttemptService.class), blacklist, twoFactor);
    User user;
    @BeforeEach void setup() {
        ReflectionTestUtils.setField(service, "SIGNER_KEY", "unit-test-signing-key-".repeat(5));
        ReflectionTestUtils.setField(service, "VALID_DURATION", 1L);
        ReflectionTestUtils.setField(service, "REFRESHABLE_DURATION", 24L);
        user = User.builder().username("learner").email("user@example.invalid").password("hash").enabled(true)
                .roles(Set.of(Role.builder().name("USER").build())).build(); user.setId(12L);
        when(users.findByUsername("learner")).thenReturn(Optional.of(user));
        when(passwords.matches("password", "hash")).thenReturn(true);
    }
    private com.dxh.Elearning.dto.response.AuthenticationResponse login() {
        return service.authenticate(AuthenticationRequest.builder().username("learner").password("password").build(), "127.0.0.1");
    }
    private boolean valid(String token) throws Exception { return service.introspect(IntrospectRequest.builder().token(token).build()).isValid(); }
    @Test void lockingBlocksExistingAccessRefreshAndNewLogin() throws Exception {
        var session = login(); assertTrue(valid(session.getAccessToken()));
        user.setAccountLocked(true); user.setAuthVersion(1);
        assertFalse(valid(session.getAccessToken()));
        assertEquals(ErrorCode.ACCOUNT_LOCKED, assertThrows(AppException.class, this::login).getErrorCode());
        assertThrows(AppException.class, () -> service.refreshToken(RefreshRequest.builder().token(session.getRefreshToken()).build()));
    }
    @Test void unlockingDoesNotReviveOldTokensButAllowsFreshLogin() throws Exception {
        var old = login(); user.setAccountLocked(false); user.setAuthVersion(2);
        assertFalse(valid(old.getAccessToken()));
        assertThrows(AppException.class, () -> service.refreshToken(RefreshRequest.builder().token(old.getRefreshToken()).build()));
        var fresh = login(); assertTrue(valid(fresh.getAccessToken()));
        assertTrue(service.refreshToken(RefreshRequest.builder().token(fresh.getRefreshToken()).build()).isAuthenticated());
    }
    @Test void pendingMfaCannotBypassAccountLock() {
        user.setIs2faEnabled(true); var pending = login(); assertTrue(pending.isRequires2fa());
        user.setAccountLocked(true); user.setAuthVersion(1);
        var request = new TwoFactorLoginRequest();
        ReflectionTestUtils.setField(request, "tempToken", pending.getTempToken());
        ReflectionTestUtils.setField(request, "code", "123456");
        assertThrows(AppException.class, () -> service.authenticateTwoFactor(request));
        verifyNoInteractions(twoFactor);
    }
    @Test void unverifiedAccountStillCannotLoginAfterUnlock() {
        user.setEnabled(false);
        assertEquals(ErrorCode.ACCOUNT_NOT_VERIFIED, assertThrows(AppException.class, this::login).getErrorCode());
    }
    @Test void deletedAccountInvalidatesToken() throws Exception {
        var session = login(); when(users.findByUsername("learner")).thenReturn(Optional.empty());
        assertFalse(valid(session.getAccessToken()));
    }
    @Test void wrongPasswordDoesNotExposeLockState() {
        user.setAccountLocked(true); when(passwords.matches(anyString(), anyString())).thenReturn(false);
        assertEquals(ErrorCode.INVALID_CREDENTIALS, assertThrows(AppException.class, this::login).getErrorCode());
    }
    @Test void legacyTokensWithoutVersionWorkOnlyBeforeFirstLockChange() throws Exception {
        var session = login();
        var original = com.nimbusds.jwt.SignedJWT.parse(session.getAccessToken());
        var builder = new com.nimbusds.jwt.JWTClaimsSet.Builder(original.getJWTClaimsSet());
        builder.claim("auth_version", null);
        var legacy = new com.nimbusds.jwt.SignedJWT(original.getHeader(), builder.build());
        legacy.sign(new com.nimbusds.jose.crypto.MACSigner("unit-test-signing-key-".repeat(5).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertTrue(valid(legacy.serialize())); user.setAuthVersion(1); assertFalse(valid(legacy.serialize()));
    }
    @Test void aCompletedLockUnlockCycleAlsoInvalidatesPendingMfa() {
        user.setIs2faEnabled(true); var pending = login(); user.setAuthVersion(2);
        var request = new TwoFactorLoginRequest();
        ReflectionTestUtils.setField(request, "tempToken", pending.getTempToken());
        ReflectionTestUtils.setField(request, "code", "123456");
        assertThrows(AppException.class, () -> service.authenticateTwoFactor(request)); verifyNoInteractions(twoFactor);
    }
}
