package com.airlinemanager.banking.domain.model;

/** Why a disbursed loan's weekly payment changed (round 9 brief, B2). */
public enum LoanTermsChangeReason {
    /** A partial repayment was paid: the payment is recomputed over the weeks left. */
    REPAYMENT,
    /** The player shortened the term. */
    SHORTEN,
    /** The player extended the term (round 10, B2): extra charges for the extra weeks. */
    EXTEND,
    /** A missed-installment penalty recomputed the payment (not emitted by the round 8 rules, see ADR 0031). */
    PENALTY
}
