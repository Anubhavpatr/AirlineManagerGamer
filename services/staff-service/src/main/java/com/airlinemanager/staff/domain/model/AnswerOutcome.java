package com.airlinemanager.staff.domain.model;

/** What a wallet answer did. */
public enum AnswerOutcome {
    /** A hiring was paid: workers hired (and any excess refunded). */
    HIRED,
    /** A hiring debit was refused. */
    HIRING_REJECTED,
    /** A debit arrived after the hiring timed out: the cost is refunded. */
    REFUND_REQUESTED,
    /** A payroll day was paid. */
    PAYROLL_PAID,
    /** A payroll day was refused: its amount is carried into the next day. */
    PAYROLL_CARRIED,
    /** A repeat, a late answer or a credit (a refund's): nothing to do. */
    NO_CHANGE
}
