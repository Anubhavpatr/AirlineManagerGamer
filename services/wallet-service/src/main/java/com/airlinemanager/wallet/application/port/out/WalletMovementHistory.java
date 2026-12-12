package com.airlinemanager.wallet.application.port.out;

import com.airlinemanager.wallet.domain.cashflow.CashFlowPeriod;
import com.airlinemanager.wallet.domain.cashflow.HistoryCursor;
import com.airlinemanager.wallet.domain.cashflow.ReasonTotal;
import com.airlinemanager.wallet.domain.cashflow.WalletMovement;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.PlayerId;

import java.util.List;

/**
 * Read side of the request log ({@code wallet_request}, ADR 0006) for the cash-flow screen
 * (ADR 0025). The rows are written once and never updated, so reads need no lock.
 */
public interface WalletMovementHistory {

    /**
     * Up to {@code max} of the player's movements in {@code currency}, ordered by
     * {@code (occurredAt DESC, requestId DESC)}, strictly after {@code before} in that order
     * ({@code null}: from the newest).
     */
    List<WalletMovement> page(PlayerId playerId, Currency currency, HistoryCursor before, int max);

    /** Sum and count per reason and outcome of the player's movements in {@code currency} within the period. */
    List<ReasonTotal> totals(PlayerId playerId, Currency currency, CashFlowPeriod period);
}
