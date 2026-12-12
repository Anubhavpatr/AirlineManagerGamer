package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** Collect a day's loss from the wallet: {@code wallet.DebitRequested}, reason {@code flight.loss}. */
public record DayDebitRequested(UUID eventId, Instant occurredAt, PlayerId playerId, RequestId requestId, long amount) implements DomainEvent {
}
