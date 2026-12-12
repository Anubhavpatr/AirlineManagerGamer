package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.model.LoanQuote;

/** {@code GET /api/banking/quote}. */
record QuoteResponse(int annualRateBp, long charges, long total, long weeklyPayment) {

    static QuoteResponse from(LoanQuote q) {
        return new QuoteResponse(q.annualRateBp(), q.charges(), q.total(), q.weeklyPayment());
    }
}
