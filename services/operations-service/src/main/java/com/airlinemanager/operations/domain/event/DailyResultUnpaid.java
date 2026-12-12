package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/** The wallet refused the day's loss; {@code amount} is carried into the next settled day. Published as {@code operations.DailyResultUnpaid}. */
public record DailyResultUnpaid(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long amount, String reason) implements DomainEvent {
}
