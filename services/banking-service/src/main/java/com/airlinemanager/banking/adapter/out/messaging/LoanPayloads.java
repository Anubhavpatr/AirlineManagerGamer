package com.airlinemanager.banking.adapter.out.messaging;

/** Payload records of {@code banking.loan.events.v1} (brief section B, frozen). Money in whole CASH. */
public final class LoanPayloads {

    private LoanPayloads() {
    }

    /** {@code banking.LoanDisbursed} v1. */
    public record LoanDisbursedPayloadV1(String loanId, String playerId, String bankId, long principal,
                                         int annualRateBp, long charges, long total, long weeklyPayment,
                                         int termWeeks) {
    }

    /** {@code banking.LoanInstallmentPaid} v1. */
    public record LoanInstallmentPaidPayloadV1(String loanId, String playerId, int installment, long amount,
                                               long remaining) {
    }

    /** {@code banking.LoanInstallmentMissed} v1. */
    public record LoanInstallmentMissedPayloadV1(String loanId, String playerId, int installment, long amount,
                                                 long penalty, int consecutiveMisses) {
    }

    /** {@code banking.LoanRepaid} v1. */
    public record LoanRepaidPayloadV1(String loanId, String playerId) {
    }

    /** {@code banking.LoanDefaulted} v1. */
    public record LoanDefaultedPayloadV1(String loanId, String playerId, long remaining) {
    }

    /**
     * {@code banking.LoanTermsChanged} v1 (round 9 brief, B2): the weekly payment of a disbursed loan changed;
     * {@code reason} one of {@code REPAYMENT}, {@code SHORTEN}, {@code PENALTY}; {@code changedAt} ISO instant.
     */
    public record LoanTermsChangedPayloadV1(String loanId, String playerId, long weeklyPayment, int weeksLeft,
                                            long remaining, String reason, String changedAt) {
    }
}
