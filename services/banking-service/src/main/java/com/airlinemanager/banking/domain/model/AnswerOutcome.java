package com.airlinemanager.banking.domain.model;

/** What a wallet answer did to a loan. */
public enum AnswerOutcome {
    /** The principal was credited: the loan is {@code ACTIVE}. */
    DISBURSED,
    /** An installment was paid; the loan stays {@code ACTIVE}. */
    INSTALLMENT_PAID,
    /** An installment was refused: penalty added, retry the next game day. */
    INSTALLMENT_MISSED,
    /** The third refused installment in a row: the loan is {@code DEFAULTED}. */
    DEFAULTED,
    /** A repayment was paid; something is still owed. */
    REPAYMENT_PAID,
    /** A repayment was refused; nothing changed but the repayment's status. */
    REPAYMENT_REJECTED,
    /** The last payment (installment or repayment) brought the remainder to 0: the loan is {@code CLOSED}. */
    REPAID,
    /** A debit arrived after its request timed out: the money is given back ({@code loan.refund}). */
    REFUND_REQUESTED,
    /** A repeat, a late answer of no consequence, or an answer of the wrong kind. */
    NO_CHANGE
}
