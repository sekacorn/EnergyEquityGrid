package com.energy.session.service;

import com.energy.session.model.*;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.warrenstrange.googleauth.GoogleAuthenticator;
import com.warrenstrange.googleauth.GoogleAuthenticatorKey;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.List;

@Service
public class AuthenticationService {

    private static final Logger logger = LoggerFactory.getLogger(AuthenticationService.class);

    // NIST SP 800-53 AC-7: Lock account after this many consecutive failures
    private static final int MAX_FAILED_ATTEMPTS = 5;
    // NIST SP 800-53 AC-7: Lockout duration in minutes
    private static final int LOCKOUT_DURATION_MINUTES = 30;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private ConsentLogRepository consentLogRepository;

    @Autowired
    private UserSessionRepository userSessionRepository;

    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final long jwtExpiration;
    private final long jwtRefreshExpiration;

    public AuthenticationService(@Value("${jwt.secret}") String secret,
                                 @Value("${jwt.expiration}") long expiration,
                                 @Value("${jwt.refresh-expiration}") long refreshExpiration) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (secret.isBlank() || bytes.length < 64) {
            throw new IllegalStateException("JWT_SECRET must be at least 64 UTF-8 bytes");
        }
        var key = new SecretKeySpec(bytes, "HmacSHA512");
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS512).build();
        decoder.setJwtValidator(new JwtTimestampValidator(Duration.ZERO));
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        if (expiration <= 0 || refreshExpiration <= 0) {
            throw new IllegalStateException("Set positive token lifetimes in milliseconds");
        }
        jwtExpiration = expiration;
        jwtRefreshExpiration = refreshExpiration;
    }

    @Value("${mfa.issuer}")
    private String mfaIssuer;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final MfaChallenges challenges = new MfaChallenges(java.time.Clock.systemUTC());
    private final GoogleAuthenticator gAuth = new GoogleAuthenticator();

    private void audit(String eventType, String username, String details, boolean success) {
        try {
            AuditLog entry = new AuditLog(eventType, username, null, null, details, success);
            auditLogRepository.save(entry);
        } catch (Exception e) {
            logger.error("Failed to write audit log ({})", e.getClass().getSimpleName());
        }
    }

    public Map<String, Object> registerUser(String username, String email, String password) {
        return registerUser(username, email, password, false);
    }

    public Map<String, Object> registerUser(String username, String email, String password, boolean consentDataProcessing) {
        if (userRepository.existsByUsername(username)) {
            return Map.of("success", false, "message", "Username already exists");
        }

        if (userRepository.existsByEmail(email)) {
            return Map.of("success", false, "message", "Email already exists");
        }

        // GDPR Article 7: Consent to data processing is required at registration
        if (!consentDataProcessing) {
            return Map.of("success", false, "message", "Consent to data processing is required to create an account (GDPR Art. 7).");
        }

        User user = new User(username, email, passwordEncoder.encode(password));
        user.getRoles().add(Role.USER);
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setConsentDataProcessing(true);
        user.setConsentDataProcessingAt(LocalDateTime.now());
        user.setPrivacyPolicyAcceptedAt(LocalDateTime.now());
        userRepository.save(user);

        // Record consent grant
        consentLogRepository.save(new ConsentLog(user.getId(), "data_processing", true));
        consentLogRepository.save(new ConsentLog(user.getId(), "privacy_policy", true));

        audit("REGISTER", username, "New user registered with GDPR consent", true);

        return Map.of(
            "success", true,
            "message", "User registered successfully",
            "userId", user.getId()
        );
    }

    public Map<String, Object> login(String username, String password) {
        Optional<User> userOpt = userRepository.findByUsername(username);

        if (userOpt.isEmpty()) {
            audit("LOGIN", username, "Unknown username", false);
            return Map.of("success", false, "message", "Invalid credentials");
        }

        User user = userOpt.get();

        // NIST AC-7: Check if account is currently locked out
        if (user.getLockoutUntil() != null && user.getLockoutUntil().isAfter(LocalDateTime.now())) {
            audit("LOGIN", username, "Account locked out", false);
            logger.warn("Login attempt for locked account");
            return Map.of("success", false, "message", "Account is temporarily locked due to too many failed attempts. Try again later.");
        }

        // Clear expired lockout
        if (user.getLockoutUntil() != null && user.getLockoutUntil().isBefore(LocalDateTime.now())) {
            user.setLockoutUntil(null);
            user.setFailedLoginAttempts(0);
        }

        if (!passwordEncoder.matches(password, user.getPassword())) {
            // NIST AC-7: Increment failed attempts and lock if threshold exceeded
            int attempts = user.getFailedLoginAttempts() + 1;
            user.setFailedLoginAttempts(attempts);

            if (attempts >= MAX_FAILED_ATTEMPTS) {
                user.setAccountNonLocked(false);
                user.setLockoutUntil(LocalDateTime.now().plusMinutes(LOCKOUT_DURATION_MINUTES));
                userRepository.save(user);
                audit("LOGIN", username, "Account locked after " + attempts + " failed attempts", false);
                logger.warn("Account locked due to {} failed login attempts", attempts);
                return Map.of("success", false, "message", "Account is temporarily locked due to too many failed attempts. Try again later.");
            }

            userRepository.save(user);
            audit("LOGIN", username, "Invalid password (attempt " + attempts + "/" + MAX_FAILED_ATTEMPTS + ")", false);
            return Map.of("success", false, "message", "Invalid credentials");
        }

        if (!user.getEnabled()) {
            audit("LOGIN", username, "Account disabled", false);
            return Map.of("success", false, "message", "Account is disabled");
        }

        // NIST AC-7: Reset failed attempts on successful login
        user.setFailedLoginAttempts(0);
        user.setLockoutUntil(null);
        user.setAccountNonLocked(true);

        if (user.getMfaEnabled()) {
            userRepository.save(user);
            audit("LOGIN", username, "MFA required", true);
            return Map.of(
                "success", true,
                "requiresMfa", true,
                "challengeId", challenges.issue(user.getId()),
                "userId", user.getId()
            );
        }

        user.setLastLogin(LocalDateTime.now());
        userRepository.save(user);
        audit("LOGIN", username, "Successful login", true);

        String token = generateToken(user);
        String refreshToken = generateRefreshToken(user);

        return Map.of(
            "success", true,
            "token", token,
            "refreshToken", refreshToken,
            "user", getUserInfo(user)
        );
    }

    public Map<String, Object> loginWithSso(String ssoProvider, String ssoUserId, String email, String name) {
        Optional<User> userOpt = userRepository.findBySsoProviderAndSsoUserId(ssoProvider, ssoUserId);

        User user;
        if (userOpt.isEmpty()) {
            user = new User();
            user.setUsername(name.replaceAll("\\s+", "").toLowerCase() + "_" + UUID.randomUUID().toString().substring(0, 8));
            user.setEmail(email);
            user.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
            user.setSsoProvider(ssoProvider);
            user.setSsoUserId(ssoUserId);
            user.getRoles().add(Role.USER);
            user.setIsEnterpriseUser(true);
            userRepository.save(user);
        } else {
            user = userOpt.get();
            user.setLastLogin(LocalDateTime.now());
            userRepository.save(user);
        }

        String token = generateToken(user);
        String refreshToken = generateRefreshToken(user);

        return Map.of(
            "success", true,
            "token", token,
            "refreshToken", refreshToken,
            "user", getUserInfo(user)
        );
    }

    public Map<String, Object> enableMfa(Long userId) {
        Optional<User> userOpt = userRepository.findById(userId);

        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        GoogleAuthenticatorKey key = gAuth.createCredentials();
        user.setMfaSecret(key.getKey());
        user.setMfaEnabled(true);
        userRepository.save(user);

        String qrCodeUrl = String.format(
            "otpauth://totp/%s:%s?secret=%s&issuer=%s",
            mfaIssuer,
            user.getUsername(),
            key.getKey(),
            mfaIssuer
        );

        return Map.of(
            "success", true,
            "secret", key.getKey(),
            "qrCodeUrl", qrCodeUrl
        );
    }

    public Map<String, Object> verifyMfa(Long userId, String challengeId, int code) {
        User user = userRepository.findById(userId).orElse(null);
        boolean eligible = user != null && Boolean.TRUE.equals(user.getEnabled())
            && Boolean.TRUE.equals(user.getAccountNonLocked()) && Boolean.TRUE.equals(user.getMfaEnabled())
            && user.getMfaSecret() != null;
        var outcome = eligible
            ? challenges.verify(userId, challengeId, () -> gAuth.authorize(user.getMfaSecret(), code))
            : MfaChallenges.Outcome.EXPIRED;
        if (outcome != MfaChallenges.Outcome.VERIFIED) {
            if (user != null) audit("MFA_VERIFY", user.getUsername(), "Challenge not verified", false);
            boolean expired = outcome == MfaChallenges.Outcome.EXPIRED;
            return Map.of("success", false, "challengeExpired", expired,
                "message", expired ? "Sign in again to request a new code." : "Invalid MFA code");
        }

        user.setLastLogin(LocalDateTime.now());
        userRepository.save(user);
        audit("MFA_VERIFY", user.getUsername(), "MFA verification successful", true);

        String token = generateToken(user);
        String refreshToken = generateRefreshToken(user);

        return Map.of(
            "success", true,
            "token", token,
            "refreshToken", refreshToken,
            "user", getUserInfo(user)
        );
    }

    public Map<String, Object> promoteToModerator(Long userId, Long adminId) {
        Optional<User> adminOpt = userRepository.findById(adminId);
        if (adminOpt.isEmpty() || !adminOpt.get().getRoles().contains(Role.ADMIN)) {
            return Map.of("success", false, "message", "Unauthorized");
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        user.getRoles().add(Role.MODERATOR);
        userRepository.save(user);
        audit("ROLE_CHANGE", user.getUsername(), "Promoted to MODERATOR by admin " + adminId, true);

        return Map.of("success", true, "message", "User promoted to moderator");
    }

    public Map<String, Object> promoteToAdmin(Long userId, Long adminId) {
        Optional<User> adminOpt = userRepository.findById(adminId);
        if (adminOpt.isEmpty() || !adminOpt.get().getRoles().contains(Role.ADMIN)) {
            audit("ROLE_CHANGE", "unknown", "Unauthorized admin promotion attempt by " + adminId, false);
            return Map.of("success", false, "message", "Unauthorized");
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        user.getRoles().add(Role.ADMIN);
        userRepository.save(user);
        audit("ROLE_CHANGE", user.getUsername(), "Promoted to ADMIN by admin " + adminId, true);

        return Map.of("success", true, "message", "User promoted to admin");
    }

    // ─── GDPR Article 15: Right of access ───────────────────────────────────
    public Map<String, Object> getUserData(Long userId) {
        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        audit("GDPR_ACCESS", user.getUsername(), "User data access request (Art. 15)", true);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", user.getId());
        data.put("username", user.getUsername());
        data.put("email", user.getEmail());
        data.put("roles", user.getRoles());
        data.put("organization", user.getOrganization());
        data.put("isEnterpriseUser", user.getIsEnterpriseUser());
        data.put("mfaEnabled", user.getMfaEnabled());
        data.put("ssoProvider", user.getSsoProvider());
        data.put("createdAt", user.getCreatedAt());
        data.put("lastLogin", user.getLastLogin());
        data.put("consentDataProcessing", user.getConsentDataProcessing());
        data.put("consentDataProcessingAt", user.getConsentDataProcessingAt());
        data.put("consentMarketing", user.getConsentMarketing());
        data.put("consentMarketingAt", user.getConsentMarketingAt());
        data.put("consentAnalytics", user.getConsentAnalytics());
        data.put("consentAnalyticsAt", user.getConsentAnalyticsAt());
        data.put("privacyPolicyAcceptedAt", user.getPrivacyPolicyAcceptedAt());

        List<Map<String, Object>> consentHistory = consentLogRepository
            .findByUserIdOrderByCreatedAtDesc(user.getId())
            .stream()
            .map(c -> {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("consentType", c.getConsentType());
                entry.put("granted", c.getGranted());
                entry.put("createdAt", c.getCreatedAt());
                return entry;
            })
            .toList();

        data.put("consentHistory", consentHistory);

        return Map.of("success", true, "data", data);
    }

    // ─── GDPR Article 20: Right to data portability ──────────────────────────
    public Map<String, Object> exportUserData(Long userId) {
        Map<String, Object> accessResult = getUserData(userId);
        if (!(Boolean) accessResult.get("success")) {
            return accessResult;
        }

        Optional<User> userOpt = userRepository.findById(userId);
        User user = userOpt.get();
        audit("GDPR_EXPORT", user.getUsername(), "User data export request (Art. 20)", true);

        // The data is returned as JSON which satisfies the "structured, commonly used,
        // machine-readable format" requirement of Article 20.
        return Map.of(
            "success", true,
            "format", "application/json",
            "data", accessResult.get("data")
        );
    }

    // ─── GDPR Article 17: Right to erasure ───────────────────────────────────
    @Transactional
    public Map<String, Object> requestDataDeletion(Long userId) {
        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        audit("GDPR_DELETION_REQUEST", user.getUsername(), "Data deletion requested (Art. 17)", true);

        // Mark deletion request timestamp — allows a grace period before hard deletion
        user.setDataDeletionRequestedAt(LocalDateTime.now());
        user.setEnabled(false);
        userRepository.save(user);

        // Immediately invalidate all sessions
        userSessionRepository.deleteByUserId(userId);

        return Map.of(
            "success", true,
            "message", "Your deletion request was recorded and your account disabled. Daily cleanup removes the account after a 30-day grace period."
        );
    }

    // ─── GDPR Article 17: Hard delete (called by scheduled job after grace period) ──
    public Map<String, Object> executeDataDeletion(Long userId) {
        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        String username = user.getUsername();

        // Delete sessions, consent log entries cascade via FK, then delete user
        userSessionRepository.deleteByUserId(userId);
        consentLogRepository.findByUserIdOrderByCreatedAtDesc(userId)
            .forEach(c -> consentLogRepository.delete(c));
        userRepository.delete(user);

        audit("GDPR_DELETION_EXECUTED", username, "User data permanently deleted (Art. 17)", true);

        return Map.of("success", true, "message", "User data permanently deleted");
    }

    // ─── GDPR Article 7: Consent management ─────────────────────────────────
    @Transactional
    public Map<String, Object> updateConsent(Long userId, String consentType, boolean granted) {
        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            return Map.of("success", false, "message", "User not found");
        }

        User user = userOpt.get();
        LocalDateTime now = LocalDateTime.now();

        switch (consentType) {
            case "data_processing" -> {
                user.setConsentDataProcessing(granted);
                user.setConsentDataProcessingAt(now);
            }
            case "marketing" -> {
                user.setConsentMarketing(granted);
                user.setConsentMarketingAt(now);
            }
            case "analytics" -> {
                user.setConsentAnalytics(granted);
                user.setConsentAnalyticsAt(now);
            }
            case "privacy_policy" -> {
                user.setPrivacyPolicyAcceptedAt(granted ? now : null);
            }
            default -> {
                return Map.of("success", false, "message", "Unknown consent type: " + consentType);
            }
        }

        userRepository.save(user);

        // Log consent change for Article 30 record-keeping
        ConsentLog log = new ConsentLog(userId, consentType, granted);
        consentLogRepository.save(log);

        audit("GDPR_CONSENT", user.getUsername(),
            "Consent " + (granted ? "granted" : "revoked") + " for " + consentType, true);

        return Map.of("success", true, "message", "Consent updated");
    }

    // ─── GDPR Article 5(1)(e): Data retention cleanup ───────────────────────
    @Transactional
    public Map<String, Object> runRetentionCleanup() {
        LocalDateTime now = LocalDateTime.now();
        int expiredSessions = userSessionRepository.deleteExpiredBefore(now.minusDays(90));
        int expiredAudits = auditLogRepository.deleteCreatedBefore(now.minusYears(2));
        List<User> pendingDeletions =
            userRepository.findByEnabledFalseAndDataDeletionRequestedAtBefore(now.minusDays(30));

        int deletedUsers = 0;
        for (User user : pendingDeletions) {
            executeDataDeletion(user.getId());
            deletedUsers++;
        }

        audit("GDPR_RETENTION", "system",
            "Retention cleanup: " + expiredSessions + " expired sessions, " + expiredAudits
                + " expired audit entries, " + deletedUsers + " deletion requests executed", true);

        return Map.of(
            "success", true,
            "expiredSessionsRemoved", expiredSessions,
            "expiredAuditEntriesRemoved", expiredAudits,
            "deletionRequestsExecuted", deletedUsers
        );
    }

    public boolean ownsAccount(String authorization, Long userId) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return false;
        try {
            Jwt claims = decoder.decode(authorization.substring(7));
            Object id = claims.getClaim("userId");
            if (!"access".equals(claims.getClaim("type")) || claims.getExpiresAt() == null
                    || !(id instanceof Long || id instanceof Integer) || userId == null
                    || userId.longValue() != ((Number) id).longValue()) return false;
            return userRepository.findById(userId)
                .filter(u -> Boolean.TRUE.equals(u.getEnabled()) && Boolean.TRUE.equals(u.getAccountNonLocked()))
                .filter(u -> u.getUsername().equals(claims.getSubject())).isPresent();
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }

    private String generateToken(User user) {
        return sign(user, "access", jwtExpiration);
    }

    private String generateRefreshToken(User user) {
        return sign(user, "refresh", jwtRefreshExpiration);
    }

    private String sign(User user, String type, long lifetime) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder()
            .subject(user.getUsername())
            .claim("userId", user.getId())
            .claim("type", type)
            .issuedAt(now)
            .expiresAt(now.plusMillis(lifetime));
        if ("access".equals(type)) {
            claims.claim("roles", user.getRoles().stream().map(Role::name).toList());
        }
        var header = JwsHeader.with(MacAlgorithm.HS512).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private Map<String, Object> getUserInfo(User user) {
        return Map.of(
            "id", user.getId(),
            "username", user.getUsername(),
            "email", user.getEmail(),
            "roles", user.getRoles(),
            "mfaEnabled", user.getMfaEnabled(),
            "isEnterpriseUser", user.getIsEnterpriseUser()
        );
    }
}
