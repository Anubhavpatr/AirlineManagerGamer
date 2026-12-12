package com.airlinemanager.wallet.adapter.in.web;

import com.airlinemanager.wallet.application.port.in.CashFlowHistoryPage;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;

import java.util.List;

/**
 * {@code { items, nextCursor }}. {@code nextCursor} is null on the last page. Pass it as
 * {@code before} to get the next (older) page.
 */
record CashFlowHistoryResponse(List<Item> items, String nextCursor) {

    static CashFlowHistoryResponse from(CashFlowHistoryPage page) {
        return new CashFlowHistoryResponse(page.items().stream().map(Item::from).toList(),
                page.nextCursor().map(HistoryCursor::encode).orElse(null));
    }

    /**
     * @param amount          signed: a credit is positive, a debit negative, a rejected debit 0
     * @param requestedAmount the positive amount asked for
     * @param rejectionCode   only for {@code DEBIT_REJECTED}, otherwise null
     */
    record Item(String requestId, String occurredAt, String outcome, long amount, long requestedAmount,
                String reason, String category, long balanceAfter, String rejectionCode) {

        static Item from(WalletMovement m) {
            return new Item(m.requestId().value().toString(), m.occurredAt().toString(), m.outcome().name(),
                    m.amount(), m.requestedAmount(), m.reason(), m.category().code(), m.balanceAfter(),
                    m.rejectionCode());
        }
    }
}
