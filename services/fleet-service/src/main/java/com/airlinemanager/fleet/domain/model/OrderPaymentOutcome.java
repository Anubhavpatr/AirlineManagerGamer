package com.airlinemanager.fleet.domain.model;

/** What the wallet's answer did to an {@link AircraftOrder}. */
public enum OrderPaymentOutcome {
    PAID,
    REJECTED,
    /** Paid after the order timed out: a refund was requested (once). */
    REFUND_REQUESTED,
    NO_CHANGE
}
