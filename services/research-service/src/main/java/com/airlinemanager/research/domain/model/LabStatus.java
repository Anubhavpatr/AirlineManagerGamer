package com.airlinemanager.research.domain.model;

/** A Lab conversion: R$ debit pending, CASH credit pending, done, or cancelled. */
public enum LabStatus {
    PAYMENT_PENDING, CREDIT_PENDING, COMPLETED, CANCELLED;

    public boolean isSettled() {
        return this == COMPLETED || this == CANCELLED;
    }
}
