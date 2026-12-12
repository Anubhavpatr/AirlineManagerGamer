package com.airlinemanager.joblease;

import jakarta.persistence.EntityManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Leases for scheduled jobs on several replicas (ADR 0019). A job runs
 * {@code if (!leases.tryAcquire(name, duration)) return;} then does its work in small transactions
 * that claim rows with {@code FOR UPDATE SKIP LOCKED}, then calls {@link #release} in a
 * {@code finally} block.
 *
 * <p>The lease only stops every replica from scanning at once. Correctness never depends on it:
 * if a lease expires mid-run, row-level {@code SKIP LOCKED} keeps two runs on disjoint rows.
 *
 * <p>Each call is its own mini transaction ({@code REQUIRES_NEW}) with one native statement;
 * nothing stays locked between calls. Must not be called inside a caller's transaction (it would
 * still work, but it would hide the caller's transaction for the duration of the call).
 */
public class JobLeases {

    static final String ACQUIRE_SQL = "INSERT INTO job_lease (name, locked_until, locked_by) VALUES (:name, :until, :me)"
            + " ON CONFLICT (name) DO UPDATE SET locked_until = :until, locked_by = :me"
            + " WHERE job_lease.locked_until < :now"
            + " RETURNING 1";

    static final String RELEASE_SQL = "UPDATE job_lease SET locked_until = :now WHERE name = :name AND locked_by = :me";

    private final EntityManager entityManager;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final String owner;

    /**
     * @param owner this process's identity, unique per process (e.g. {@code <app>:<uuid>}), at most 100 chars
     */
    public JobLeases(EntityManager entityManager, PlatformTransactionManager transactionManager, Clock clock,
                     String owner) {
        this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.owner = Objects.requireNonNull(owner, "owner");
        if (owner.isBlank() || owner.length() > 100) {
            throw new IllegalArgumentException("owner must be 1 to 100 characters");
        }
        this.tx = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** This process's {@code locked_by} value. */
    public String owner() {
        return owner;
    }

    /**
     * Takes the lease {@code name} for {@code duration} if it is free or expired (or already ours
     * and expired). One statement: {@code INSERT … ON CONFLICT DO UPDATE … WHERE locked_until < now}.
     *
     * @return {@code true} if this process holds the lease now
     */
    public boolean tryAcquire(String name, Duration duration) {
        requireName(name);
        if (duration == null || duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("The lease duration must be positive");
        }
        Instant now = clock.instant();
        Instant until = now.plus(duration);
        List<?> rows = tx.execute(status -> entityManager.createNativeQuery(ACQUIRE_SQL)
                .setParameter("name", name)
                .setParameter("until", until)
                .setParameter("me", owner)
                .setParameter("now", now)
                .getResultList());
        return rows != null && !rows.isEmpty();
    }

    /** Ends the lease early if this process holds it; otherwise does nothing. */
    public void release(String name) {
        requireName(name);
        Instant now = clock.instant();
        tx.executeWithoutResult(status -> entityManager.createNativeQuery(RELEASE_SQL)
                .setParameter("now", now)
                .setParameter("name", name)
                .setParameter("me", owner)
                .executeUpdate());
    }

    private static void requireName(String name) {
        if (name == null || name.isBlank() || name.length() > 100) {
            throw new IllegalArgumentException("The lease name must be 1 to 100 characters");
        }
    }
}
