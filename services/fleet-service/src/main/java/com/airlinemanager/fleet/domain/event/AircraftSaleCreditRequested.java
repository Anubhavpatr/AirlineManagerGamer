package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/**
 * The sale's money: sent as {@code wallet.CreditRequested} (reason {@code aircraft.sale}) under
 * {@code requestId}, like a refund (ADR 0011, ADR 0020). A credit cannot be rejected.
 */
public record AircraftSaleCreditRequested(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                                          RequestId requestId, Money amount)
        implements DomainEvent {
}
