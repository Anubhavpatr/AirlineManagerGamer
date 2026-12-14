package com.airlinemanager.fleet.domain.model;

/** States of an {@link AircraftOrder} (ADR 0039). */
public enum OrderStatus {
    /** The debit for the total waits for the wallet's answer. */
    PAYMENT_PENDING,
    /** Paid; the fulfilment job creates the aircraft one by one. */
    PAID,
    /** Every aircraft of the order exists. */
    COMPLETED,
    /** The wallet refused the debit. */
    REJECTED,
    /** No answer within the payment timeout; a late debit is refunded. */
    TIMED_OUT;

    public boolean isSettled() {
        return this == COMPLETED || this == REJECTED || this == TIMED_OUT;
    }
}
