package com.energy.session.service;

import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import static com.energy.session.service.MfaChallenges.Outcome.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MfaChallengesTest {
    @Configuration(proxyBeanMethods = false)
    static class Database {
        // Only a disposable test database is supported. Each fixture has its own schema.
        private final DataSource source = create();
        final JdbcTemplate db = new JdbcTemplate(source);

        private static DataSource create() {
            String name = "challenge_" + UUID.randomUUID().toString().replace("-", "");
            String url = System.getenv("ENERGY_TEST_PG_URL");
            DriverManagerDataSource source;
            if (url == null) {
                source = new DriverManagerDataSource("jdbc:h2:mem:" + name + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
            } else {
                if (!url.startsWith("jdbc:postgresql://127.0.0.1:")) {
                    throw new IllegalArgumentException("Use a disposable loopback PostgreSQL service");
                }
                source = new DriverManagerDataSource(url, System.getenv("ENERGY_TEST_PG_USER"),
                        System.getenv("ENERGY_TEST_PG_PASSWORD"));
                new JdbcTemplate(source).execute("CREATE SCHEMA " + name);
                source.setSchema(name);
            }
            var jdbc = new JdbcTemplate(source);
            jdbc.execute("CREATE TABLE users (id BIGINT PRIMARY KEY)");
            jdbc.execute("INSERT INTO users VALUES (5),(6),(81)");
            new ResourceDatabasePopulator(new ClassPathResource(
                    "db/migration/V5__shared_mfa_challenges.sql")).execute(source);
            return source;
        }

        @Bean
        MfaChallenges worker() {
            return withClock(Clock.systemUTC());
        }

        MfaChallenges withClock(Clock clock) {
            return new MfaChallenges(db, new DataSourceTransactionManager(source), clock);
        }
    }

    @Test
    void onlyOneOfTwoWorkersCanConsume() throws Exception {
        var database = new Database();
        var first = database.worker();
        var second = database.worker();
        String stale = first.issue(5L);
        String live = second.issue(5L);
        assertEquals(EXPIRED, first.verify(5L, stale, () -> fail("stale credential checked")));
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var results = List.of(first, second).stream()
                    .map(worker -> pool.submit((Callable<MfaChallenges.Outcome>) () -> {
                        start.await(5, TimeUnit.SECONDS);
                        return worker.verify(5L, live, () -> true);
                    })).toList();
            var outcomes = List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS));
            assertTrue(outcomes.contains(VERIFIED) && outcomes.contains(EXPIRED));
            assertEquals(EXPIRED, first.verify(5L, live, () -> true));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cleanupPreservesCurrentChallenges() {
        var database = new Database();
        var clock = mock(Clock.class);
        var now = java.time.Instant.parse("2026-10-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var challenges = database.withClock(clock);
        challenges.issue(5L);
        when(clock.instant()).thenReturn(now.plusSeconds(300));
        String valid = challenges.issue(6L);
        challenges.expire();
        assertEquals(1, database.db.queryForObject("SELECT count(*) FROM mfa_challenges", Integer.class));
        assertEquals(VERIFIED, challenges.verify(6L, valid, () -> true));
    }

    @Test
    void challengesExpireAndBoundRetries() {
        var clock = mock(java.time.Clock.class);
        var now = java.time.Instant.parse("2026-10-01T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var challenges = new Database().withClock(clock);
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
