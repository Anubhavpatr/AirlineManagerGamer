package com.airlinemanager.staff.domain.model;

/** Where a training request stands (round 12 brief T-g: {@code GET /api/staff/training/{requestId}}). */
public enum TrainingStatus {
    /** The debit of the training cost waits for the wallet. */
    PAYMENT_PENDING,
    /** Paid: the workers moved up a level at once (capped at the eligible ones, the excess refunded). */
    TRAINED,
    /** The wallet refused the debit: nothing changed. */
    REJECTED,
    /** No wallet answer within the payment timeout: nothing changed; a late debit is refunded. */
    TIMED_OUT
}
