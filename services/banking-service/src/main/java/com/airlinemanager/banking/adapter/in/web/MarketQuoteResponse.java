package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.model.LoanQuote;
import com.airlinemanager.banking.domain.model.MarketQuote;

import java.time.LocalDate;

/** {@code GET /api/banking/market-quote} (brief M-d). */
record MarketQuoteResponse(String bankId, long principal, int termWeeks, int annualRateBp, int ratingAdjustmentBp,
                           long charges, long total, long weeklyPayment, String rating, LocalDate forecastGameDay) {

    static MarketQuoteResponse from(MarketQuote m) {
        LoanQuote q = m.quote();
        return new MarketQuoteResponse(q.bankId().code(), q.principal(), q.termWeeks(), q.annualRateBp(),
                m.ratingAdjustmentBp(), q.charges(), q.total(), q.weeklyPayment(), m.rating().name(),
                m.forecastGameDay());
    }
}
