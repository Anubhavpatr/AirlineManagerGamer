package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/**
 * Operations' replica of one bank loan (round 9 brief, B1; not an aggregate): its weekly payment and whether
 * it is still charged. Built from {@code banking.loan.events.v1}: {@code LoanDisbursed} → {@code ACTIVE},
 * {@code LoanTermsChanged} → new weekly payment when its {@code changedAt} is newer, {@code LoanRepaid} →
 * {@code CLOSED}, {@code LoanDefaulted} → {@code DEFAULTED} (still charged). A closed loan never changes again.
 */
public record LoanCharge(UUID loanId, PlayerId playerId, long weeklyPayment, LoanChargeStatus status,
                         Instant changedAt) {

    public static final String INVALID = "operations.invalid_loan_charge";
    static final int DAYS_PER_WEEK = 7;

    public LoanCharge {
        Preconditions.requireNonNull(loanId, INVALID, "loanId is required");
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(weeklyPayment >= 0, INVALID, "weeklyPayment must not be negative");
        Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.requireNonNull(changedAt, INVALID, "changedAt is required");
    }

    /** The row a loan event creates when the replica has none yet. */
    public static LoanCharge first(UUID loanId, PlayerId playerId, LoanEvent event, Long weeklyPayment, Instant at) {
        Preconditions.requireNonNull(event, INVALID, "event is required");
        return switch (event) {
            case DISBURSED, TERMS_CHANGED -> new LoanCharge(loanId, playerId, weeklyPayment == null ? 0 : weeklyPayment,
                    LoanChargeStatus.ACTIVE, at);
            case REPAID -> new LoanCharge(loanId, playerId, 0, LoanChargeStatus.CLOSED, at);
            case DEFAULTED -> new LoanCharge(loanId, playerId, 0, LoanChargeStatus.DEFAULTED, at);
        };
    }

    /** The loan events this replica reads. */
    public enum LoanEvent { DISBURSED, TERMS_CHANGED, REPAID, DEFAULTED }

    /** This row after {@code event} (itself when nothing changes). */
    public LoanCharge apply(LoanEvent event, Long newWeeklyPayment, Instant at) {
        Preconditions.requireNonNull(event, INVALID, "event is required");
        Preconditions.requireNonNull(at, INVALID, "at is required");
        if (status == LoanChargeStatus.CLOSED) {
            return this;
        }
        return switch (event) {
            case DISBURSED -> this; // the row was created by this loan's earlier events
            case TERMS_CHANGED -> newWeeklyPayment == null || !at.isAfter(changedAt) ? this
                    : new LoanCharge(loanId, playerId, newWeeklyPayment, status, at);
            case REPAID -> new LoanCharge(loanId, playerId, weeklyPayment, LoanChargeStatus.CLOSED, latest(at));
            case DEFAULTED -> status == LoanChargeStatus.DEFAULTED ? this
                    : new LoanCharge(loanId, playerId, weeklyPayment, LoanChargeStatus.DEFAULTED, latest(at));
        };
    }

    private Instant latest(Instant at) {
        return at.isAfter(changedAt) ? at : changedAt;
    }

    /** {@code ACTIVE} and {@code DEFAULTED} loans are charged. */
    public boolean isCharged() {
        return status != LoanChargeStatus.CLOSED;
    }

    /** {@code floorDiv(Σ weeklyPayment of the charged loans, 7)}: one game day's loan charges. */
    public static long dailyCharges(Collection<LoanCharge> loans) {
        Preconditions.requireNonNull(loans, INVALID, "loans are required");
        long weekly = 0;
        for (LoanCharge loan : loans) {
            if (loan.isCharged()) {
                weekly = Math.addExact(weekly, loan.weeklyPayment());
            }
        }
        return Math.floorDiv(weekly, DAYS_PER_WEEK);
    }
}
