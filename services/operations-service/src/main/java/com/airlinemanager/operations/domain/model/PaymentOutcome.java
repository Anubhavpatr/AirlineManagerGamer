package com.airlinemanager.operations.domain.model;

/** What a wallet answer did to a daily result or a study. */
public enum PaymentOutcome {
    /** Result {@code SETTLED} or study {@code COMPLETED}. */
    SETTLED,
    /** Result {@code UNPAID} (loss carried) or study {@code CANCELLED}. */
    REJECTED,
    /** A study's fee arrived after it was cancelled: refund requested. */
    REFUND_REQUESTED,
    /** A repeat, a late answer or an answer of the wrong kind: nothing changed. */
    NO_CHANGE
}
