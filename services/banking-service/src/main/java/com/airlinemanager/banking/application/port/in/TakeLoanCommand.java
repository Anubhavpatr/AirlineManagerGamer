package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.util.Objects;

/** A player takes a loan. The player id comes from the token. */
public record TakeLoanCommand(PlayerId playerId, BankId bankId, long principal, int termWeeks) {

    public TakeLoanCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(bankId, "bankId");
    }
}
