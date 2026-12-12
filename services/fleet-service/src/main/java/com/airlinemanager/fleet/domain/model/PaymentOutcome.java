package com.airlinemanager.fleet.domain.model;

/** What a wallet answer (or the payment timeout) did to an aircraft. */
public enum PaymentOutcome {
    /** Purchase paid: {@code IN_DELIVERY}, {@code AircraftDeliveryScheduled} recorded (ADR 0020). */
    DELIVERY_SCHEDULED,
    /** Purchase refused or timed out: {@code CANCELLED}, {@code AircraftOrderCancelled} recorded. */
    ORDER_CANCELLED,
    /** Check paid: wear reset, {@code MaintenanceCheckCompleted} recorded. */
    CHECK_COMPLETED,
    /** Check refused or timed out: {@code MaintenanceCheckRejected} recorded. */
    CHECK_REJECTED,
    /** Paid after the request had expired: {@code AircraftRefundRequested} recorded. */
    REFUND_REQUESTED,
    /** A repeat, or an answer that no longer matters: nothing changed. */
    NO_CHANGE
}
