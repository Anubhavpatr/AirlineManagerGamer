package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.domaincore.Preconditions;

import java.util.UUID;

/** Identity of a {@link Loan}. */
public record LoanId(UUID value) {

    public static final String INVALID = "banking.invalid_loan_id";

    public LoanId {
        Preconditions.requireNonNull(value, INVALID, "Loan id is required");
    }

    public static LoanId newId() {
        return new LoanId(UUID.randomUUID());
    }

    public static LoanId of(String value) {
        try {
            return new LoanId(UUID.fromString(value));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvariantViolationException(INVALID, "Loan id must be a UUID");
        }
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
