package com.airlinemanager.operations.application.port.in;

/** Cancels studies whose fee got no answer within the payment timeout ({@code operations.payment_timeout}). */
public interface CancelOverdueStudiesUseCase {

    int MAX_BATCH = 25;

    /** One mini transaction: claims up to {@code limit} overdue studies {@code FOR UPDATE SKIP LOCKED} and cancels each the domain still finds overdue. */
    OverdueBatch cancelOverdueBatch(int limit);
}
