package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/** A game day's result was paid out or collected (or was zero). Published as {@code operations.DailyResultSettled}. {@code passengers}: both legs; {@code routes}: route lines of the day. */
public record DailyResultSettled(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long revenue, long costs, long profit, long passengers, int routes) implements DomainEvent {
}
