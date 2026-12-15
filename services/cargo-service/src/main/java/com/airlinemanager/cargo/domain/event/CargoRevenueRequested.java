package com.airlinemanager.cargo.domain.event;

import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.domaincore.DomainEvent;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A cargo day earned money: {@code wallet.CreditRequested} {@code cargo.revenue} in CASH. */
public record CargoRevenueRequested(UUID eventId, Instant occurredAt, PlayerId playerId, UUID requestId,
                                    LocalDate gameDay, long amount) implements DomainEvent {
}
