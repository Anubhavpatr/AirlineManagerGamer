package com.airlinemanager.joblease;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobLeasesTest {

    static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");

    final EntityManager entityManager = mock(EntityManager.class);
    final Query query = mock(Query.class);
    final RecordingTransactionManager transactions = new RecordingTransactionManager();
    final JobLeases leases = new JobLeases(entityManager, transactions, Clock.fixed(NOW, ZoneOffset.UTC), "svc:me");

    @BeforeEach
    void stubQuery() {
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);
        when(query.setParameter(anyString(), any())).thenReturn(query);
    }

    @Test
    void acquiresWhenTheUpsertReturnsARow() {
        when(query.getResultList()).thenReturn(List.of(1));

        assertThat(leases.tryAcquire("fleet.worn-out", Duration.ofMinutes(2))).isTrue();

        verify(entityManager).createNativeQuery(JobLeases.ACQUIRE_SQL);
        verify(query).setParameter("name", "fleet.worn-out");
        verify(query).setParameter("now", NOW);
        verify(query).setParameter("until", NOW.plus(Duration.ofMinutes(2)));
        verify(query).setParameter("me", "svc:me");
    }

    @Test
    void doesNotAcquireWhenAnotherProcessHoldsAnUnexpiredLease() {
        when(query.getResultList()).thenReturn(List.of());

        assertThat(leases.tryAcquire("fleet.worn-out", Duration.ofMinutes(2))).isFalse();
    }

    @Test
    void eachCallIsItsOwnCommittedMiniTransaction() {
        when(query.getResultList()).thenReturn(List.of(1));
        when(query.executeUpdate()).thenReturn(1);

        leases.tryAcquire("network.payment-timeout", Duration.ofSeconds(60));
        leases.release("network.payment-timeout");

        assertThat(transactions.propagations).containsExactly(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW, TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(transactions.commits).isEqualTo(2);
    }

    @Test
    void releaseOnlyTouchesOurOwnLease() {
        when(query.executeUpdate()).thenReturn(0);

        leases.release("fleet.payment-timeout");

        verify(entityManager).createNativeQuery(JobLeases.RELEASE_SQL);
        verify(query).setParameter("me", "svc:me");
        verify(query).setParameter("now", NOW);
        assertThat(JobLeases.RELEASE_SQL).contains("locked_by = :me");
    }

    @Test
    void theStatementOnlyTakesAnExpiredLease() {
        assertThat(JobLeases.ACQUIRE_SQL)
                .contains("ON CONFLICT (name) DO UPDATE")
                .contains("WHERE job_lease.locked_until < :now")
                .contains("RETURNING 1");
    }

    @Test
    void rejectsBadArguments() {
        assertThatThrownBy(() -> leases.tryAcquire("", Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> leases.tryAcquire("x", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JobLeases(entityManager, transactions, Clock.systemUTC(), " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void processOwnerIsUniquePerCallAndFitsTheColumn() {
        String a = JobLeaseAutoConfiguration.processOwner("network-service");
        String b = JobLeaseAutoConfiguration.processOwner("network-service");
        assertThat(a).startsWith("network-service:").isNotEqualTo(b);
        assertThat(JobLeaseAutoConfiguration.processOwner("x".repeat(200))).hasSizeLessThanOrEqualTo(100);
    }

    static final class RecordingTransactionManager implements PlatformTransactionManager {
        final List<Integer> propagations = new ArrayList<>();
        int commits;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            propagations.add(definition.getPropagationBehavior());
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            commits++;
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }
}
