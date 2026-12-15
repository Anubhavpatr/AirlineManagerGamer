package com.airlinemanager.banking.application.port.in;

import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Banking's reading of {@code operations.DailyResultSettled} or {@code operations.DailyResultUnpaid} v1: the
 * structural profit of the player's settled game day; {@code structuralProfit} {@code null} when the event did not
 * carry it (nothing is recorded then).
 */
public record StructuralProfitFact(UUID eventId, PlayerId playerId, LocalDate gameDay, Long structuralProfit) {

    public StructuralProfitFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(gameDay, "gameDay");
    }
}
