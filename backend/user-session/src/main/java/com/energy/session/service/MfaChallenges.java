package com.energy.session.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Shared pending password verifications. No OTPs or challenge credentials are persisted. */
@Component
final class MfaChallenges {
    private static final Duration LIFETIME = Duration.ofMinutes(5);
    enum Outcome { VERIFIED, RETRY, EXPIRED }

    private final JdbcTemplate db;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Autowired
    MfaChallenges(JdbcTemplate db, PlatformTransactionManager manager) {
        this(db, manager, Clock.systemUTC());
    }

    MfaChallenges(JdbcTemplate db, PlatformTransactionManager manager, Clock clock) {
        this.db = db;
        this.transactions = new TransactionTemplate(manager);
        this.clock = clock;
    }

    private static String digest(String id) {
        try {
            var sha = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(sha.digest(id.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    String issue(Long userId) {
        return transactions.execute(tx -> {
            // The parent row exists even on first login. Competing issuers for this
            // account must serialize before deleting and replacing its challenge.
            db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
            db.update("DELETE FROM mfa_challenges WHERE user_id = ?", userId);
            String id = UUID.randomUUID().toString();
            db.update("""
                INSERT INTO mfa_challenges(user_id, challenge_digest, expires_at, attempts_left)
                VALUES (?, ?, ?, 5)
                """, userId, digest(id), clock.instant().plus(LIFETIME).atOffset(ZoneOffset.UTC));
            return id;
        });
    }

    Outcome verify(Long userId, String id, BooleanSupplier valid) {
        if (id == null || id.length() != 36) return Outcome.EXPIRED;
        return transactions.execute(tx -> {
            var rows = db.query("""
                SELECT expires_at, attempts_left FROM mfa_challenges
                WHERE user_id = ? AND challenge_digest = ? FOR UPDATE
                """, (rs, n) -> new Pending(rs.getTimestamp(1).toInstant(), rs.getInt(2)), userId, digest(id));
            if (rows.isEmpty()) return Outcome.EXPIRED;
            var pending = rows.get(0);
            boolean accepted = clock.instant().isBefore(pending.expiry()) && valid.getAsBoolean();
            if (!clock.instant().isBefore(pending.expiry()) || accepted || pending.attempts() == 1) {
                db.update("DELETE FROM mfa_challenges WHERE user_id = ?", userId);
                return accepted && clock.instant().isBefore(pending.expiry()) ? Outcome.VERIFIED : Outcome.EXPIRED;
            }
            db.update("UPDATE mfa_challenges SET attempts_left = attempts_left - 1 WHERE user_id = ?", userId);
            return Outcome.RETRY;
        });
    }

    private record Pending(Instant expiry, int attempts) {}

    @Scheduled(fixedDelay = 60000)
    void expire() {
        db.update("DELETE FROM mfa_challenges WHERE expires_at <= ?", clock.instant().atOffset(ZoneOffset.UTC));
    }
}
