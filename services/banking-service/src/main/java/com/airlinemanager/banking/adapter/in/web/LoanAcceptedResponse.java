package com.airlinemanager.banking.adapter.in.web;

import com.airlinemanager.banking.domain.model.Loan;

/**
 * {@code 202} of {@code POST /api/banking/loans} and (round 12) {@code POST /api/banking/market-loans}: waits for the
 * wallet's credit. Round 12, additive: {@code kind} and {@code forecast} ({@code null} for an express loan).
 */
record LoanAcceptedResponse(String loanId, String status, long principal, int annualRateBp, long charges, long total,
                            long weeklyPayment, String kind, ForecastDto forecast) {

    static LoanAcceptedResponse from(Loan l) {
        return new LoanAcceptedResponse(l.id().toString(), l.status().name(), l.principal(), l.annualRateBp(),
                l.charges(), l.total(), l.weeklyPayment(), l.kind().name(), ForecastDto.from(l.forecast().orElse(null)));
    }
}
