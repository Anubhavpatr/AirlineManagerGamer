package com.airlinemanager.joblease;

import com.airlinemanager.joblease.testapp.JobLeaseTestApplication;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Two (or more) competing instances on one real PostgreSQL. Needs Docker: runs in CI with {@code integrationTest}. */
@Tag("integration")
@Testcontainers
@SpringBootTest(classes = JobLeaseTestApplication.class, properties = {
        "spring.application.name=lease-test",
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:job-lease-schema.sql"
})
class JobLeasesIntegrationTest {

    static final String JOB = "test.job";

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired EntityManager entityManager;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JobLeases autoConfigured;

    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-12T10:00:00Z"));

    @BeforeEach
    void clean() {
        new TransactionTemplate(transactionManager).executeWithoutResult(s ->
                entityManager.createNativeQuery("DELETE FROM job_lease").executeUpdate());
    }

    JobLeases instance(String owner) {
        return new JobLeases(entityManager, transactionManager, new MovableClock(now), owner);
    }

    @Test
    void autoConfigurationRegistersALeaseWithAProcessOwner() {
        assertThat(autoConfigured.owner()).startsWith("lease-test:");
    }

    @Test
    void onlyOneOfTwoInstancesGetsTheLeaseUntilItExpiresOrIsReleased() {
        JobLeases a = instance("a");
        JobLeases b = instance("b");

        assertThat(a.tryAcquire(JOB, Duration.ofSeconds(60))).isTrue();
        assertThat(b.tryAcquire(JOB, Duration.ofSeconds(60))).isFalse();
        assertThat(a.tryAcquire(JOB, Duration.ofSeconds(60))).as("not re-entrant while unexpired").isFalse();

        b.release(JOB); // not b's lease: no effect
        assertThat(b.tryAcquire(JOB, Duration.ofSeconds(60))).isFalse();

        now.set(now.get().plusSeconds(61)); // a crashed: the lease expires
        assertThat(b.tryAcquire(JOB, Duration.ofSeconds(60))).isTrue();
        assertThat(a.tryAcquire(JOB, Duration.ofSeconds(60))).isFalse();

        b.release(JOB);
        now.set(now.get().plusMillis(1));
        assertThat(a.tryAcquire(JOB, Duration.ofSeconds(60))).isTrue();
    }

    @Test
    void leasesOfDifferentJobsAreIndependent() {
        assertThat(instance("a").tryAcquire("job.one", Duration.ofSeconds(60))).isTrue();
        assertThat(instance("b").tryAcquire("job.two", Duration.ofSeconds(60))).isTrue();
    }

    @Test
    void exactlyOneOfManyConcurrentInstancesWins() throws Exception {
        int replicas = 8;
        ExecutorService pool = Executors.newFixedThreadPool(replicas);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < replicas; i++) {
                JobLeases replica = instance("replica-" + i);
                Callable<Boolean> attempt = () -> {
                    start.await();
                    return replica.tryAcquire(JOB, Duration.ofSeconds(60));
                };
                results.add(pool.submit(attempt));
            }
            start.countDown();
            int winners = 0;
            for (Future<Boolean> r : results) {
                winners += r.get() ? 1 : 0;
            }
            assertThat(winners).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    static final class MovableClock extends Clock {
        private final AtomicReference<Instant> now;

        MovableClock(AtomicReference<Instant> now) {
            this.now = now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}
