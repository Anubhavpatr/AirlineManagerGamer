package com.airlinemanager.operations.domain.model;

/** A replicated loan's state as far as the daily charge is concerned (round 9 brief, B1). */
public enum LoanChargeStatus {
    /** Disbursed and being repaid: charged. */
    ACTIVE,
    /** Repaid in full: not charged. */
    CLOSED,
    /** Defaulted: still charged (the debt is still repaid). */
    DEFAULTED
}
