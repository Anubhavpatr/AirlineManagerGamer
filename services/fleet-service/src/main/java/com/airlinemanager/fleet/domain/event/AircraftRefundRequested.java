package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** A payment arrived after its request had expired: give it back. Sent as {@code wallet.CreditRequested} (reason {@code aircraft.refund}) under {@code refundRequestId}. */
public record AircraftRefundRequested(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId, RequestId refundRequestId, Money amount, RequestId paidRequestId)
        implements DomainEvent {
}
