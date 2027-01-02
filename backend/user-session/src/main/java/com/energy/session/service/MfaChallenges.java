package com.energy.session.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** One pending password verification per account for this service instance. */
final class MfaChallenges {
    private static final Duration LIFETIME = Duration.ofMinutes(5);
    private static final int MAX_PENDING = 4096;
    private record Challenge(String id, Instant expiry, int attemptsLeft) {}
    enum Outcome { VERIFIED, RETRY, EXPIRED }

    private final Map<Long, Challenge> pending = new LinkedHashMap<>();
    private final Clock clock;

    MfaChallenges(Clock clock) {
        this.clock = clock;
    }

    synchronized String issue(Long userId) {
        pending.remove(userId);
        if (pending.size() >= MAX_PENDING) {
            pending.remove(pending.keySet().iterator().next());
        }
        String id = UUID.randomUUID().toString();
        pending.put(userId, new Challenge(id, clock.instant().plus(LIFETIME), 5));
        return id;
    }

    // Check the local authenticator and consume the challenge in one critical section.
    synchronized Outcome verify(Long userId, String id, BooleanSupplier valid) {
        Challenge challenge = pending.get(userId);
        if (challenge == null || !challenge.id().equals(id)) return Outcome.EXPIRED;
        pending.remove(userId);
        if (!clock.instant().isBefore(challenge.expiry())) return Outcome.EXPIRED;
        if (valid.getAsBoolean()) return Outcome.VERIFIED;
        if (challenge.attemptsLeft() <= 1) return Outcome.EXPIRED;
        pending.put(userId, new Challenge(id, challenge.expiry(), challenge.attemptsLeft() - 1));
        return Outcome.RETRY;
    }
}
