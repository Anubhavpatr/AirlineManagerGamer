package com.airlinemanager.research.domain.model;

/** What a wallet answer did to a research or a Lab conversion. */
public enum PaymentOutcome {
    /** The saga moved on: research started, Lab credit asked for, Lab completed. */
    APPLIED,
    /** The debit was refused: research back to AVAILABLE, conversion CANCELLED. */
    REJECTED,
    /** A debit arrived after its payment timed out: refund requested (once). */
    REFUND_REQUESTED,
    /** A repeat, a late answer or one of the wrong kind: nothing changed. */
    NO_CHANGE
}
