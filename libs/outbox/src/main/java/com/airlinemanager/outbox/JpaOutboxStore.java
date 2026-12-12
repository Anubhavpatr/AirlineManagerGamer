package com.airlinemanager.outbox;

import jakarta.persistence.EntityManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every SQL statement of the outbox relay (ADR 0018). Each public method runs exactly one
 * statement in its own {@code REQUIRES_NEW} mini transaction through a {@link TransactionTemplate}
 * and commits before returning, so no transaction or row lock is ever held while the relay talks
 * to Kafka (rule R2 of the round 5 brief).
 *
 * <p>The statements are <b>native SQL</b> through the {@link EntityManager}, which ARCHITECTURE.md
 * section 9 allows for infrastructure: JPQL has no {@code FOR UPDATE SKIP LOCKED} inside a
 * subquery, no {@code UPDATE … RETURNING}, no row-value comparison and no {@code LIMIT} in a
 * {@code DELETE}. Every callback update is fenced by {@code lock_token} and {@code status =
 * 'PENDING'}: if the lease expired and another replica re-claimed the row, the update matches
 * nothing and the caller is told so.
 */
final class JpaOutboxStore implements OutboxStore {

    private static final String REAP = """
            UPDATE outbox_event
               SET status = 'DEAD', dead_at = :now,
                   last_error = coalesce(last_error, 'lease expired after max attempts')
             WHERE status = 'PENDING' AND locked_until < :now AND attempts >= :maxAttempts
            RETURNING id, event_type, attempts, last_error
            """;

    private static final String CLAIM = """
            UPDATE outbox_event o
               SET locked_until = :lockedUntil, lock_token = :token, attempts = o.attempts + 1
             WHERE o.id IN (
                   SELECT c.id
                     FROM outbox_event c
                    WHERE c.status = 'PENDING'
                      AND c.next_attempt_at <= :now
                      AND (c.locked_until IS NULL OR c.locked_until < :now)
                      AND c.attempts < :maxAttempts
                      AND NOT EXISTS (
                          SELECT 1
                            FROM outbox_event p
                           WHERE p.status = 'PENDING'
                             AND p.aggregate_type = c.aggregate_type
                             AND p.aggregate_id = c.aggregate_id
                             AND (p.occurred_at, p.id) < (c.occurred_at, c.id))
                    ORDER BY c.occurred_at, c.id
                    LIMIT :batch
                    FOR UPDATE SKIP LOCKED)
            RETURNING o.id, o.aggregate_type, o.aggregate_id, o.event_type, o.event_version, o.topic,
                      CAST(o.payload AS text), o.occurred_at, o.attempts
            """;

    private static final String PUBLISHED = """
            UPDATE outbox_event
               SET status = 'PUBLISHED', published_at = :now, locked_until = NULL, lock_token = NULL,
                   last_error = NULL
             WHERE id = :id AND lock_token = :token AND status = 'PENDING'
            """;

    private static final String RESCHEDULE = """
            UPDATE outbox_event
               SET next_attempt_at = :nextAttemptAt, last_error = :error, locked_until = NULL,
                   lock_token = NULL
             WHERE id = :id AND lock_token = :token AND status = 'PENDING'
            """;

    private static final String DEAD = """
            UPDATE outbox_event
               SET status = 'DEAD', dead_at = :now, last_error = :error, locked_until = NULL,
                   lock_token = NULL
             WHERE id = :id AND lock_token = :token AND status = 'PENDING'
            """;

    private static final String CLEANUP = """
            DELETE FROM outbox_event
             WHERE id IN (SELECT id
                            FROM outbox_event
                           WHERE status = 'PUBLISHED' AND published_at < :cutoff
                           ORDER BY published_at
                           LIMIT :n
                           FOR UPDATE SKIP LOCKED)
            """;

    private static final String OLDEST_PENDING =
            "SELECT min(occurred_at) FROM outbox_event WHERE status = 'PENDING'";

    private final EntityManager entityManager;
    private final TransactionTemplate tx;
    private final TransactionTemplate readOnlyTx;

    /** @param entityManager the shared (transaction-bound) {@code EntityManager} proxy */
    JpaOutboxStore(EntityManager entityManager, PlatformTransactionManager transactionManager) {
        this.entityManager = entityManager;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readOnlyTx.setReadOnly(true);
    }

    @Override
    public List<DeadEvent> reapExhausted(Instant now, int maxAttempts) {
        return tx.execute(status -> rows(entityManager.createNativeQuery(REAP)
                .setParameter("now", now)
                .setParameter("maxAttempts", maxAttempts)
                .getResultList())
                .stream()
                .map(r -> new DeadEvent(uuid(r[0]), (String) r[1], number(r[2]), (String) r[3]))
                .toList());
    }

    @Override
    public List<ClaimedEvent> claim(Instant now, Instant lockedUntil, UUID token, int maxAttempts, int limit) {
        return tx.execute(status -> rows(entityManager.createNativeQuery(CLAIM)
                .setParameter("now", now)
                .setParameter("lockedUntil", lockedUntil)
                .setParameter("token", token)
                .setParameter("maxAttempts", maxAttempts)
                .setParameter("batch", limit)
                .getResultList())
                .stream()
                .map(r -> new ClaimedEvent(uuid(r[0]), (String) r[1], (String) r[2], (String) r[3],
                        number(r[4]), (String) r[5], (String) r[6], instant(r[7]), number(r[8])))
                // UPDATE … RETURNING has no guaranteed order.
                .sorted(Comparator.comparing(ClaimedEvent::occurredAt).thenComparing(ClaimedEvent::id))
                .toList());
    }

    @Override
    public boolean markPublished(UUID id, UUID token, Instant now) {
        return update(PUBLISHED, id, token, "now", now, null);
    }

    @Override
    public boolean reschedule(UUID id, UUID token, Instant nextAttemptAt, String error) {
        return update(RESCHEDULE, id, token, "nextAttemptAt", nextAttemptAt, error);
    }

    @Override
    public boolean markDead(UUID id, UUID token, Instant now, String error) {
        return update(DEAD, id, token, "now", now, error);
    }

    @Override
    public int deletePublishedBefore(Instant cutoff, int limit) {
        Integer deleted = tx.execute(status -> entityManager.createNativeQuery(CLEANUP)
                .setParameter("cutoff", cutoff)
                .setParameter("n", limit)
                .executeUpdate());
        return deleted == null ? 0 : deleted;
    }

    @Override
    public Optional<Instant> oldestPendingOccurredAt() {
        return readOnlyTx.execute(status -> {
            Object oldest = entityManager.createNativeQuery(OLDEST_PENDING).getSingleResult();
            return Optional.ofNullable(oldest == null ? null : instant(oldest));
        });
    }

    private boolean update(String sql, UUID id, UUID token, String instantName, Instant instant, String error) {
        Integer updated = tx.execute(status -> {
            var query = entityManager.createNativeQuery(sql)
                    .setParameter("id", id)
                    .setParameter("token", token)
                    .setParameter(instantName, instant);
            if (error != null) {
                query.setParameter("error", error);
            }
            return query.executeUpdate();
        });
        return updated != null && updated > 0;
    }

    @SuppressWarnings("unchecked")
    private static List<Object[]> rows(List<?> result) {
        return (List<Object[]>) result;
    }

    private static UUID uuid(Object value) {
        return value instanceof UUID u ? u : UUID.fromString(value.toString());
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    /** The JDBC driver and Hibernate version decide the Java type of a native {@code timestamptz}. */
    static Instant instant(Object value) {
        return switch (value) {
            case Instant i -> i;
            case OffsetDateTime o -> o.toInstant();
            case ZonedDateTime z -> z.toInstant();
            case Timestamp t -> t.toInstant();
            default -> throw new IllegalStateException("Unexpected timestamp type " + value.getClass());
        };
    }
}
