package com.airlinemanager.banking.domain.model;

import com.airlinemanager.banking.domain.exception.InvalidAmountException;
import com.airlinemanager.domaincore.Preconditions;

/**
 * The price of a loan (brief section B):
 *
 * <pre>
 * loanRate      = min(dailyRate + 20 bp × max(0, termWeeks − 4), maxBp + 400 bp)   (source: longer → higher)
 * charges       = floor(principal × loanRate × termWeeks / (10,000 × 52))            (source: added to the amount)
 * total         = principal + charges
 * weeklyPayment = ceil(total / termWeeks)                                            (source: total / period)
 * </pre>
 */
public record LoanQuote(BankId bankId, long principal, int termWeeks, int annualRateBp, long charges, long total,
                        long weeklyPayment) {

    public static final String INVALID = "banking.invalid_quote";

    public LoanQuote {
        Preconditions.requireNonNull(bankId, INVALID, "bankId is required");
        Preconditions.require(principal > 0 && termWeeks >= 1 && annualRateBp > 0 && charges >= 0, INVALID,
                "principal, term and rate must be positive");
        Preconditions.require(total == principal + charges, INVALID, "total = principal + charges");
        Preconditions.require(weeklyPayment == LoanRules.weeklyPayment(total, termWeeks), INVALID,
                "weeklyPayment = ceil(total / termWeeks)");
    }

    /**
     * Prices {@code principal} over {@code termWeeks} at {@code bank} on a day whose rate is {@code dailyRateBp}.
     *
     * @throws com.airlinemanager.banking.domain.exception.InvalidTermException   the bank does not offer the term
     * @throws InvalidAmountException principal below {@link LoanRules#MIN_PRINCIPAL}
     */
    public static LoanQuote of(Bank bank, int dailyRateBp, long principal, int termWeeks) {
        return of(bank, dailyRateBp, principal, termWeeks, null);
    }

    /**
     * Round 12 (brief M-a): a market loan's price, the loan rate moved by {@code ratingAdjustmentBp} and floored at
     * 100 bp ({@link MarketQuote#adjustedRateBp}); {@code null}: an express loan, unchanged.
     */
    public static LoanQuote of(Bank bank, int dailyRateBp, long principal, int termWeeks, Integer ratingAdjustmentBp) {
        Preconditions.requireNonNull(bank, INVALID, "bank is required");
        bank.requireTerm(termWeeks);
        if (principal < LoanRules.MIN_PRINCIPAL) {
            throw new InvalidAmountException("The smallest loan is " + LoanRules.MIN_PRINCIPAL + ", not " + principal);
        }
        int rate = ratingAdjustmentBp == null ? loanRateBp(bank, dailyRateBp, termWeeks)
                : MarketQuote.adjustedRateBp(loanRateBp(bank, dailyRateBp, termWeeks), ratingAdjustmentBp);
        long charges = charges(principal, rate, termWeeks);
        long total = Math.addExact(principal, charges);
        return new LoanQuote(bank.id(), principal, termWeeks, rate, charges, total,
                LoanRules.weeklyPayment(total, termWeeks));
    }

    /** The daily rate plus the term surcharge, capped at the bank's maximum plus 400 bp. */
    public static int loanRateBp(Bank bank, int dailyRateBp, int termWeeks) {
        long surcharge = (long) LoanRules.TERM_SURCHARGE_BP_PER_WEEK
                * Math.max(0, termWeeks - LoanRules.SURCHARGE_FREE_WEEKS);
        long cap = (long) bank.maxRateBp() + LoanRules.RATE_CAP_ABOVE_MAX_BP;
        return (int) Math.min(dailyRateBp + surcharge, cap);
    }

    /** {@code floor(principal × rateBp × termWeeks / (10,000 × 52))}. */
    public static long charges(long principal, int rateBp, int termWeeks) {
        return Math.multiplyExact(Math.multiplyExact(principal, (long) rateBp), (long) termWeeks)
                / (LoanRules.BP * LoanRules.WEEKS_PER_YEAR);
    }
}
