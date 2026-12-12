package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.PlayerId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** From {@code operations.DailyResultSettled} v1: what Home shows of a settled game day (ADR 0023). */
public record DailyResultSettledFact(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay,
                                     long revenue, long costs, long profit) {

    public DailyResultSettledFact {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(gameDay, "gameDay");
    }
}
