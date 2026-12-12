package com.airlinemanager.banking.domain.model;

/** What the payment timeout did to a loan whose request got no answer in time. */
public enum TimeoutOutcome {
    /** Nothing was overdue (re-check failed). */
    NONE,
    /** The disbursement credit was sent again with the same request id (the wallet de-duplicates it). */
    DISBURSEMENT_RESENT,
    /** The installment attempt timed out; the next attempt is the next game day, without penalty. */
    INSTALLMENT_TIMED_OUT,
    /** The repayment was cancelled ({@code banking.payment_timeout}). */
    REPAYMENT_CANCELLED
}
