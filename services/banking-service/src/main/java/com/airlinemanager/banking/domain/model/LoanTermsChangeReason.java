package com.airlinemanager.banking.domain.model;

/** Why a disbursed loan's weekly payment changed (round 9 brief, B2). */
public enum LoanTermsChangeReason {
    /** A partial repayment was paid: the payment is recomputed over the weeks left. */
    REPAYMENT,
    /** The player shortened the term. */
    SHORTEN,
    /** A missed-installment penalty recomputed the payment (not emitted by the round 8 rules, see ADR 0031). */
    PENALTY
}
