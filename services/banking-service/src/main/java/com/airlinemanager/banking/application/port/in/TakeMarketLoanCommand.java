package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.util.Objects;

/**
 * A player takes a market loan with a forecast of the structural profit of {@code today + 8}. The player id comes
 * from the token; {@code forecast} may be {@code null} (refused as {@code banking.invalid_forecast}).
 */
public record TakeMarketLoanCommand(PlayerId playerId, BankId bankId, long principal, int termWeeks, Long forecast) {

    public TakeMarketLoanCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(bankId, "bankId");
    }
}
