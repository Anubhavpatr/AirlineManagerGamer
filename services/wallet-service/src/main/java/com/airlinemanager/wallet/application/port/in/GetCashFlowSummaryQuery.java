package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;

/** The player's own income and expenses in a period, per category (ADR 0025). Read-only. */
public interface GetCashFlowSummaryQuery {

    /**
     * @throws com.airlinemanager.domaincore.InvariantViolationException {@code wallet.invalid_range}
     *         or {@code wallet.range_too_large}
     */
    CashFlowSummary summary(CashFlowSummaryRequest request);
}
