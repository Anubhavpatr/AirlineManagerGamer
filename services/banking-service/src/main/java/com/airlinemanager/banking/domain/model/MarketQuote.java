package com.airlinemanager.banking.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;

/**
 * The price of a market loan (brief M-a): the express price rule ({@link LoanQuote}) at
 * {@code max(100 bp, loanRate + rating adjustment)}, where {@code loanRate} is the bank's rate for the term (round
 * 8 rule: daily rate + term surcharge, capped). {@code forecastGameDay} = {@code today + 8}.
 */
public record MarketQuote(LoanQuote quote, Rating rating, int ratingAdjustmentBp, LocalDate forecastGameDay) {

    public MarketQuote {
        Preconditions.requireNonNull(quote, LoanQuote.INVALID, "quote is required");
        Preconditions.requireNonNull(rating, LoanQuote.INVALID, "rating is required");
        Preconditions.requireNonNull(forecastGameDay, LoanQuote.INVALID, "forecastGameDay is required");
    }

    /**
     * @throws com.airlinemanager.banking.domain.exception.InvalidTermException   the bank does not offer the term
     * @throws com.airlinemanager.banking.domain.exception.InvalidAmountException principal below the minimum
     */
    public static MarketQuote of(Bank bank, int dailyRateBp, long principal, int termWeeks, Rating rating,
                                 LocalDate today) {
        Preconditions.requireNonNull(rating, LoanQuote.INVALID, "rating is required");
        Preconditions.requireNonNull(today, LoanQuote.INVALID, "today is required");
        LoanQuote quote = LoanQuote.of(bank, dailyRateBp, principal, termWeeks, rating.rateAdjustmentBp());
        return new MarketQuote(quote, rating, rating.rateAdjustmentBp(),
                today.plusDays(MarketRules.FORECAST_DAYS_AHEAD));
    }

    /** {@code max(100, rate + adjustment)}. */
    public static int adjustedRateBp(int loanRateBp, int adjustmentBp) {
        return Math.max(MarketRules.MIN_RATE_BP, loanRateBp + adjustmentBp);
    }
}
