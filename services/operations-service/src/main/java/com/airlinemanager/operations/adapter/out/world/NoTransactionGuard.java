package com.airlinemanager.operations.adapter.out.world;

import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Run-time half of ADR 0019 rule R2: a remote call refuses to run inside a database transaction.
 * Catches what ArchUnit cannot see (a non-transactional bean called from a transactional one).
 */
final class NoTransactionGuard {

    private NoTransactionGuard() {
    }

    static void requireNoTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Remote call inside a database transaction");
        }
    }
}
