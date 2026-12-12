package com.airlinemanager.outbox;

import jakarta.persistence.EntityManager;

import java.nio.charset.StandardCharsets;

/**
 * PostgreSQL transaction-scoped advisory locks through JPA native queries. A lock is released
 * automatically when the surrounding transaction commits or rolls back.
 *
 * <p>Used for pessimistic locking of things that have no row yet (e.g. a username being
 * registered). The outbox relay no longer uses an advisory lock: every replica relays, kept apart by
 * row leases and {@code SKIP LOCKED} (ADR 0018).
 */
public final class AdvisoryLocks {

    private AdvisoryLocks() {
    }

    /** Blocks until the lock is acquired. Must be called inside a transaction. */
    public static void lockForTransaction(EntityManager entityManager, long key) {
        entityManager.createNativeQuery("SELECT CAST(pg_advisory_xact_lock(:key) AS text)")
                .setParameter("key", key)
                .getSingleResult();
    }

    /** Returns immediately; {@code true} if acquired. Must be called inside a transaction. */
    public static boolean tryLockForTransaction(EntityManager entityManager, long key) {
        Object acquired = entityManager.createNativeQuery("SELECT pg_try_advisory_xact_lock(:key)")
                .setParameter("key", key)
                .getSingleResult();
        return Boolean.TRUE.equals(acquired);
    }

    /**
     * Stable 64-bit FNV-1a hash of {@code namespace:value}, so every replica derives the same key.
     * Namespaces keep keys of different kinds (e.g. usernames and emails) apart.
     */
    public static long key(String namespace, String value) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : (namespace + ":" + value).getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xff);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
