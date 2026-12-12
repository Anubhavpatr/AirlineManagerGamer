package com.airlinemanager.wallet.application.port.in;

import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;

import java.util.List;
import java.util.Optional;

/**
 * Movements newest first, and where the next (older) page starts: empty on the last page.
 */
public record CashFlowHistoryPage(List<WalletMovement> items, Optional<HistoryCursor> nextCursor) {

    public CashFlowHistoryPage {
        items = List.copyOf(items);
    }
}
