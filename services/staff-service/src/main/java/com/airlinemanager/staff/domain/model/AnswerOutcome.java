package com.airlinemanager.staff.domain.model;

/** What a wallet answer did. */
public enum AnswerOutcome {
    /** A hiring was paid: workers hired (and any excess refunded). */
    HIRED,
    /** A hiring debit was refused. */
    HIRING_REJECTED,
    /** A training was paid: workers trained (and any excess refunded; round 12). */
    TRAINED,
    /** A training debit was refused (round 12). */
    TRAINING_REJECTED,
    /** A debit arrived after the hiring or training timed out: the cost is refunded. */
    REFUND_REQUESTED,
    /** A payroll day was paid. */
    PAYROLL_PAID,
    /** A payroll day was refused: its amount is carried into the next day. */
    PAYROLL_CARRIED,
    /** A repeat, a late answer or a credit (a refund's): nothing to do. */
    NO_CHANGE
}
