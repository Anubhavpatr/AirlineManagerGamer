package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** From {@code operations.DailyResultUnpaid} v1: the day's loss the wallet could not take (ADR 0023). */
public record DailyResultUnpaidFact(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay,
                                    long amount) {

    public DailyResultUnpaidFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(gameDay, "gameDay");
    }
}
