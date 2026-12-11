package com.airlinemanager.network.domain.model;

/** What a wallet answer did to a route, a hub or an audit. */
public enum PaymentOutcome {
    /** {@code PENDING_PAYMENT → ACTIVE}; {@code RouteOpened} recorded. */
    OPENED,
    /** {@code PENDING_PAYMENT → CANCELLED}; {@code RouteOpeningCancelled} recorded. */
    CANCELLED,
    /** Debit applied after the route was cancelled: {@code RouteRefundRequested} recorded. */
    REFUND_REQUESTED,
    /** A repeat, or an answer that no longer matters: nothing changed. */
    NO_CHANGE
}
