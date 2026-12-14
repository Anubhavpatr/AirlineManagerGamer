package com.airlinemanager.staff.domain.model;

/** Where a hiring request stands (round 10 brief, A: {@code GET /api/staff/hiring/{requestId}}). */
public enum HiringStatus {
    /** The debit of the hiring cost waits for the wallet. */
    PAYMENT_PENDING,
    /** Paid: the workers became permanent (any excess beyond the jobs was refunded). */
    HIRED,
    /** The wallet refused the debit: nothing changed. */
    REJECTED,
    /** No wallet answer within the payment timeout: nothing changed; a late debit is refunded. */
    TIMED_OUT
}
