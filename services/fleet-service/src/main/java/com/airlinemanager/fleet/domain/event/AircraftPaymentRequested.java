package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The purchase price must be taken from the player's wallet: sent as {@code wallet.DebitRequested} (reason {@code aircraft.purchase}). */
public record AircraftPaymentRequested(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, RequestId requestId, Money amount)
        implements DomainEvent {
}
