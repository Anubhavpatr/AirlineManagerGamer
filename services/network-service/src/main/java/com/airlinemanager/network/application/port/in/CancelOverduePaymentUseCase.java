package com.airlinemanager.network.application.port.in;

/**
 * Cancels routes, hub purchases and audits with reason {@code network.payment_timeout} if they still
 * wait for payment after the payment timeout. Re-checks under the row lock, so concurrent runs are safe.
 */
public interface CancelOverduePaymentUseCase {

    /** At most this many rows per {@link #cancelOverdueBatch} transaction (ADR 0019). */
    int MAX_BATCH = 25;

    /**
     * One mini transaction: claims up to {@code limit} (at most {@link #MAX_BATCH}) overdue rows of
     * {@code kind} with {@code FOR UPDATE SKIP LOCKED}, so replicas take disjoint rows, and cancels each
     * one the domain still finds overdue. The payment timeout job calls this until a batch comes back
     * short.
     */
    OverdueBatch cancelOverdueBatch(OverduePayment.Kind kind, int limit);

    /**
     * Cancels this one route, hub purchase or audit under its row lock (blocking), after checking again.
     *
     * @return {@code true} if it was cancelled
     */
    boolean cancelIfOverdue(OverduePayment payment);
}
