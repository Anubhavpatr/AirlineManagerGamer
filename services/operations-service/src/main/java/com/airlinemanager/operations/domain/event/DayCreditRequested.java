package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** Pay a day's positive net amount into the wallet: {@code wallet.CreditRequested}, reason {@code flight.revenue}. */
public record DayCreditRequested(UUID eventId, Instant occurredAt, PlayerId playerId, RequestId requestId, long amount) implements DomainEvent {
}
