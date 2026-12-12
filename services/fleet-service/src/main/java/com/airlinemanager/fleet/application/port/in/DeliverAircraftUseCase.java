package com.airlinemanager.fleet.application.port.in;

/**
 * Delivers paid aircraft whose delivery is due (ADR 0020). Used by the {@code fleet.delivery} job.
 */
public interface DeliverAircraftUseCase {

    /** At most this many aircraft per {@link #deliverDueBatch} transaction (ADR 0019). */
    int MAX_BATCH = 25;

    /**
     * One mini transaction: claims up to {@code limit} (at most {@link #MAX_BATCH}) aircraft in delivery
     * that are due now with {@code FOR UPDATE SKIP LOCKED}, so replicas take disjoint rows, and delivers
     * each one the domain still finds due. The job calls this until a batch comes back short.
     */
    DeliveryBatch deliverDueBatch(int limit);
}
