package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/**
 * The total of a multiple-aircraft order must be taken from the player's wallet: sent as
 * {@code wallet.DebitRequested} (reason {@code aircraft.purchase}) under the order's {@code requestId} (ADR 0039).
 */
public record AircraftOrderPaymentRequested(UUID eventId, Instant occurredAt, AircraftOrderId orderId,
                                            PlayerId playerId, RequestId requestId, Money amount)
        implements DomainEvent {
}
