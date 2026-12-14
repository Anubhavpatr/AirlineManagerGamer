package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/**
 * An order's total was debited after the order had timed out: give it back. Sent as
 * {@code wallet.CreditRequested} (reason {@code aircraft.refund}) under {@code refundRequestId} (ADR 0039).
 */
public record AircraftOrderRefundRequested(UUID eventId, Instant occurredAt, AircraftOrderId orderId,
                                           PlayerId playerId, RequestId refundRequestId, Money amount,
                                           RequestId paidRequestId)
        implements DomainEvent {
}
