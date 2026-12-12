package com.airlinemanager.wallet.application.service;

import com.airlinemanager.wallet.application.port.in.CashFlowHistoryPage;
import com.airlinemanager.wallet.application.port.in.CashFlowHistoryRequest;
import com.airlinemanager.wallet.application.port.in.GetCashFlowHistoryQuery;
import com.airlinemanager.wallet.application.port.out.WalletMovementHistory;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Keyset pagination over the request log (ADR 0025): fetches one row more than the page to learn
 * whether an older page exists, so there is no {@code COUNT}.
 */
public class GetCashFlowHistoryService implements GetCashFlowHistoryQuery {

    private final WalletMovementHistory history;

    public GetCashFlowHistoryService(WalletMovementHistory history) {
        this.history = history;
    }

    /**
     * A plain read-only transaction without a lock: {@code wallet_request} rows are written once and
     * never updated, and nothing is written back. No remote call.
     */
    @Override
    @Transactional(readOnly = true)
    public CashFlowHistoryPage history(CashFlowHistoryRequest request) {
        List<WalletMovement> rows = history.page(request.playerId(), request.currency(), request.before(),
                request.limit() + 1);
        if (rows.size() <= request.limit()) {
            return new CashFlowHistoryPage(rows, Optional.empty());
        }
        List<WalletMovement> page = rows.subList(0, request.limit());
        return new CashFlowHistoryPage(page, Optional.of(page.get(page.size() - 1).cursor()));
    }
}
