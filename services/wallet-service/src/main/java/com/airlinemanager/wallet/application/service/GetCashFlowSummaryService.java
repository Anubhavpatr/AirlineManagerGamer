package com.airlinemanager.wallet.application.service;

import com.airlinemanager.wallet.application.port.in.CashFlowSummaryRequest;
import com.airlinemanager.wallet.application.port.in.GetCashFlowSummaryQuery;
import com.airlinemanager.wallet.application.port.out.WalletMovementHistory;
import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.CashFlowSummary;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Income and expenses per category from the request log (ADR 0025). */
public class GetCashFlowSummaryService implements GetCashFlowSummaryQuery {

    private final WalletMovementHistory history;
    private final Clock clock;

    public GetCashFlowSummaryService(WalletMovementHistory history, Clock clock) {
        this.history = history;
        this.clock = clock;
    }

    /**
     * Validates the period before touching the database. Then a plain read-only transaction without a
     * lock: {@code wallet_request} rows are written once and never updated. No remote call.
     */
    @Override
    @Transactional(readOnly = true)
    public CashFlowSummary summary(CashFlowSummaryRequest request) {
        CashFlowPeriod period = CashFlowPeriod.resolve(request.from(), request.to(), clock.instant());
        return CashFlowSummary.of(period, request.currency(),
                history.totals(request.playerId(), request.currency(), period));
    }
}
