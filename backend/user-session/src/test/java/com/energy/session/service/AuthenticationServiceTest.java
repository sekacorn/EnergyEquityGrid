package com.energy.session.service;

import com.energy.session.model.*;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Test suite for AuthenticationService
 * Tests user registration, login, MFA, SSO, and role management
 */
@SpringJUnitConfig(AuthenticationService.class)
@TestPropertySource(properties = {
    "jwt.secret=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    "jwt.expiration=14400000", "jwt.refresh-expiration=86400000", "mfa.issuer=Test"
})
public class AuthenticationServiceTest {

    @Autowired
    private AuthenticationService authenticationService;

    @MockBean
    private UserRepository userRepository;

    @MockBean
    private AuditLogRepository auditLogRepository;

    @MockBean
    private ConsentLogRepository consentLogRepository;

    @MockBean
    private UserSessionRepository userSessionRepository;

    @BeforeEach
    void setUp() {
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            if (saved.getId() == null) saved.setId(1L);
            return saved;
        });
    }

    @Test
    void testRegisterUser_Success() {
        when(userRepository.existsByUsername("testuser")).thenReturn(false);
        when(userRepository.existsByEmail("test@example.com")).thenReturn(false);

        Map<String, Object> result = authenticationService.registerUser(
            "testuser",
            "test@example.com",
            "password123",
            true  // GDPR consent
        );

        assertTrue((Boolean) result.get("success"));
        assertEquals("User registered successfully", result.get("message"));
        verify(userRepository, times(1)).save(any(User.class));
    }

    @Test
    void testRegisterUser_NoConsent() {
        when(userRepository.existsByUsername("testuser")).thenReturn(false);
        when(userRepository.existsByEmail("test@example.com")).thenReturn(false);

        Map<String, Object> result = authenticationService.registerUser(
            "testuser",
            "test@example.com",
            "password123",
            false  // no GDPR consent
        );

        assertFalse((Boolean) result.get("success"));
        assertTrue(result.get("message").toString().contains("Consent"));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void testRegisterUser_UsernameExists() {
        when(userRepository.existsByUsername("testuser")).thenReturn(true);

        Map<String, Object> result = authenticationService.registerUser(
            "testuser",
            "test@example.com",
            "password123"
        );

        assertFalse((Boolean) result.get("success"));
        assertEquals("Username already exists", result.get("message"));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void testLogin_Success_NoMFA() {
        User user = new User("testuser", "test@example.com", new BCryptPasswordEncoder().encode("password123"));
        user.setId(1L);
        user.setMfaEnabled(false);
        user.setEnabled(true);
        user.setAccountNonLocked(true);

        when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(user));

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        var response = authenticationService.login("testuser", "password123");
        assertEquals(true, response.get("success"));
        String access = "Bearer " + response.get("token");
        assertTrue(authenticationService.ownsAccount(access, 1L));
        assertFalse(authenticationService.ownsAccount(access, 2L));
        assertFalse(authenticationService.ownsAccount("Bearer " + response.get("refreshToken"), 1L));
        assertFalse(authenticationService.ownsAccount(null, 1L));
        user.setEnabled(false);
        assertFalse(authenticationService.ownsAccount(access, 1L));
    }

    @Test
    void keepsHs512NumericIdentityRolesAndTokenLifetimes() throws Exception {
        var user = new User("member", "member@example.invalid", new BCryptPasswordEncoder().encode("pass"));
        user.setId(4_500_000_000L);
        user.setEnabled(true);
        user.setAccountNonLocked(true);
        user.setMfaEnabled(false);
        when(userRepository.findByUsername("member")).thenReturn(Optional.of(user));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        var response = authenticationService.login("member", "pass");
        String key = "0123456789abcdef".repeat(4);
        var verifier = new MACVerifier(key.getBytes(StandardCharsets.UTF_8));
        for (String field : java.util.List.of("token", "refreshToken")) {
            boolean access = field.equals("token");
            var signed = SignedJWT.parse((String) response.get(field));
            assertEquals(JWSAlgorithm.HS512, signed.getHeader().getAlgorithm());
            assertTrue(signed.verify(verifier));
            var claims = signed.getJWTClaimsSet();
            assertEquals(user.getUsername(), claims.getSubject());
            assertEquals(user.getId(), claims.getLongClaim("userId"));
            assertEquals(access ? "access" : "refresh", claims.getStringClaim("type"));
            assertEquals(access ? 14_400_000L : 86_400_000L,
                    claims.getExpirationTime().getTime() - claims.getIssueTime().getTime());
            if (access) assertEquals(java.util.List.of("USER"), claims.getStringListClaim("roles"));
            else assertNull(claims.getClaim("roles"));
        }
        String bearer = "Bearer " + response.get("token");
        assertTrue(authenticationService.ownsAccount(bearer, user.getId()));
        user.setAccountNonLocked(false);
        assertFalse(authenticationService.ownsAccount(bearer, user.getId()));
        assertThrows(IllegalStateException.class, () -> new AuthenticationService("short", 1000, 2000));
    }

    @Test
    void cleanupLimitsAuditRetentionAndProcessesOnlyDueAccounts() {
        var before = LocalDateTime.now();
        when(auditLogRepository.deleteCreatedBefore(any())).thenReturn(5);
        when(userRepository.findByEnabledFalseAndDataDeletionRequestedAtBefore(any()))
            .thenReturn(java.util.List.of());
        var result = authenticationService.runRetentionCleanup();
        var after = LocalDateTime.now();
        assertEquals(5, result.get("expiredAuditEntriesRemoved"));
        verify(auditLogRepository).deleteCreatedBefore(argThat(t ->
            !t.isBefore(before.minusYears(2)) && !t.isAfter(after.minusYears(2))));
        verify(userSessionRepository).deleteExpiredBefore(argThat(t ->
            !t.isBefore(before.minusDays(90)) && !t.isAfter(after.minusDays(90))));
        verify(userRepository).findByEnabledFalseAndDataDeletionRequestedAtBefore(argThat(t ->
            !t.isBefore(before.minusDays(30)) && !t.isAfter(after.minusDays(30))));
        verify(userRepository, never()).delete(any());
    }

    @Test
    void testEnableMFA_Success() {
        User user = new User("testuser", "test@example.com", "password");
        user.setId(1L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenReturn(user);

        Map<String, Object> result = authenticationService.enableMfa(1L);

        assertTrue((Boolean) result.get("success"));
        assertNotNull(result.get("secret"));
        assertNotNull(result.get("qrCodeUrl"));
    }

    @Test
    void testPromoteToModerator_Success() {
        User admin = new User("admin", "admin@example.com", "password");
        admin.setId(1L);
        admin.getRoles().add(Role.ADMIN);

        User user = new User("user", "user@example.com", "password");
        user.setId(2L);

        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userRepository.findById(2L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenReturn(user);

        Map<String, Object> result = authenticationService.promoteToModerator(2L, 1L);

        assertTrue((Boolean) result.get("success"));
        verify(userRepository, times(1)).save(any(User.class));
    }

    @Test
    void testPromoteToModerator_Unauthorized() {
        User nonAdmin = new User("user", "user@example.com", "password");
        nonAdmin.setId(1L);
        nonAdmin.getRoles().add(Role.USER);

        when(userRepository.findById(1L)).thenReturn(Optional.of(nonAdmin));

        Map<String, Object> result = authenticationService.promoteToModerator(2L, 1L);

        assertFalse((Boolean) result.get("success"));
        assertEquals("Unauthorized", result.get("message"));
    }

    @Test
    void testLogin_AccountLockedOut() {
        User user = new User("lockeduser", "locked@example.com", "encodedPassword");
        user.setId(1L);
        user.setEnabled(true);
        user.setAccountNonLocked(false);
        user.setFailedLoginAttempts(5);
        user.setLockoutUntil(LocalDateTime.now().plusMinutes(30));

        when(userRepository.findByUsername("lockeduser")).thenReturn(Optional.of(user));

        Map<String, Object> result = authenticationService.login("lockeduser", "anyPassword");

        assertFalse((Boolean) result.get("success"));
        assertTrue(result.get("message").toString().contains("temporarily locked"));
    }

    @Test
    void testGdprAccessData() {
        User user = new User("gdpruser", "gdpr@example.com", "password");
        user.setId(10L);
        user.setConsentDataProcessing(true);
        user.setConsentDataProcessingAt(LocalDateTime.now());

        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(consentLogRepository.findByUserIdOrderByCreatedAtDesc(10L)).thenReturn(java.util.List.of());

        Map<String, Object> result = authenticationService.getUserData(10L);

        assertTrue((Boolean) result.get("success"));
        assertNotNull(result.get("data"));
    }

    @Test
    void testGdprDeleteRequest() {
        User user = new User("deleteuser", "delete@example.com", "password");
        user.setId(11L);

        when(userRepository.findById(11L)).thenReturn(Optional.of(user));
        when(userRepository.save(any(User.class))).thenReturn(user);

        Map<String, Object> result = authenticationService.requestDataDeletion(11L);

        assertTrue((Boolean) result.get("success"));
        assertTrue(result.get("message").toString().contains("deletion request"));
        verify(userSessionRepository, times(1)).deleteByUserId(11L);
    }

    @Test
    void testLoginWithSSO_NewUser() {
        when(userRepository.findBySsoProviderAndSsoUserId("google", "123456"))
            .thenReturn(Optional.empty());

        Map<String, Object> result = authenticationService.loginWithSso(
            "google",
            "123456",
            "test@example.com",
            "Test User"
        );

        assertTrue((Boolean) result.get("success"));
        assertNotNull(result.get("token"));
        verify(userRepository, times(1)).save(any(User.class));
    }

    @Test
    void passwordThenAuthenticatorIssuesOnlyOneSession() {
        var authenticator = new com.warrenstrange.googleauth.GoogleAuthenticator();
        var user = new User("mfa", "mfa@example.invalid", new BCryptPasswordEncoder().encode("example"));
        user.setId(81L);
        user.setMfaEnabled(true);
        user.setMfaSecret(authenticator.createCredentials().getKey());
        when(userRepository.findByUsername("mfa")).thenReturn(Optional.of(user));
        when(userRepository.findById(81L)).thenReturn(Optional.of(user));

        var challenge = authenticationService.login("mfa", "example");
        assertEquals(true, challenge.get("requiresMfa"));
        assertFalse(challenge.containsKey("token"));
        String id = (String) challenge.get("challengeId");
        int code = authenticator.getTotpPassword(user.getMfaSecret());
        assertEquals(false, authenticationService.verifyMfa(81L, "another", code).get("success"));
        var session = authenticationService.verifyMfa(81L, id, code);
        assertNotNull(session.get("token"));
        assertEquals(true, authenticationService.verifyMfa(81L, id, code).get("challengeExpired"));
    }

    @Test
    void challengesExpireAndBoundRetries() {
        var clock = mock(java.time.Clock.class);
        var now = java.time.Instant.parse("2026-10-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var challenges = new MfaChallenges(clock);
        var id = challenges.issue(5L);
        assertEquals(MfaChallenges.Outcome.EXPIRED, challenges.verify(6L, id, () -> true));
        for (int i = 1; i < 5; i++) {
            assertEquals(MfaChallenges.Outcome.RETRY, challenges.verify(5L, id, () -> false));
        }
        assertEquals(MfaChallenges.Outcome.EXPIRED, challenges.verify(5L, id, () -> false));
        assertEquals(MfaChallenges.Outcome.EXPIRED, challenges.verify(5L, id, () -> true));
        String replacement = challenges.issue(5L);
        assertEquals(MfaChallenges.Outcome.RETRY, challenges.verify(5L, replacement, () -> false));
        when(clock.instant()).thenReturn(now.plusSeconds(300));
        assertEquals(MfaChallenges.Outcome.EXPIRED, challenges.verify(5L, replacement, () -> true));
    }
}
