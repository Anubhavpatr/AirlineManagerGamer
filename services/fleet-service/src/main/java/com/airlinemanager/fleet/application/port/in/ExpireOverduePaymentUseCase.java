package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftId;

/**
 * Expires one aircraft's pending money request with reason {@code fleet.payment_timeout} if it is
 * still overdue: a purchase is cancelled, a check dropped. Re-checks under the row lock.
 */
public interface ExpireOverduePaymentUseCase {

    /** At most this many aircraft per {@link #expireOverdueBatch} transaction (ADR 0019). */
    int MAX_BATCH = 25;

    /**
     * One mini transaction: claims up to {@code limit} (at most {@link #MAX_BATCH}) aircraft with an
     * overdue money request with {@code FOR UPDATE SKIP LOCKED}, so replicas take disjoint rows, and
     * expires each request the domain still finds overdue. The job calls this until a batch comes
     * back short.
     */
    OverdueBatch expireOverdueBatch(int limit);

    /**
     * One mini transaction on multiple-aircraft orders (ADR 0039): claims up to {@code limit} (at most
     * {@link #MAX_BATCH}) orders whose debit is overdue with {@code FOR UPDATE SKIP LOCKED} and times out each
     * one the domain still finds overdue. The job calls this after the aircraft batches.
     */
    OverdueBatch expireOverdueOrderBatch(int limit);

    /** @return {@code true} if a request expired */
    boolean expireIfOverdue(AircraftId aircraftId);
}
