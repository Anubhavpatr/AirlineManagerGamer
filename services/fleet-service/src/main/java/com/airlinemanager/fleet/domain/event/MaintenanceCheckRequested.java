package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** A check must be paid: sent as {@code wallet.DebitRequested} (reason {@code aircraft.check_a} / {@code aircraft.check_d}). */
public record MaintenanceCheckRequested(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, CheckType check, RequestId requestId, Money cost)
        implements DomainEvent {
}
