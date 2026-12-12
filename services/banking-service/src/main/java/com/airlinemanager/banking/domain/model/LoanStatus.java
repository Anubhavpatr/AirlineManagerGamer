package com.airlinemanager.banking.domain.model;

/** {@code PENDING_DISBURSEMENT → ACTIVE → CLOSED}, or {@code ACTIVE → DEFAULTED → CLOSED} (repaid by the player). */
public enum LoanStatus { PENDING_DISBURSEMENT, ACTIVE, CLOSED, DEFAULTED }
