package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/**
 * The audit fee was taken after the audit had been cancelled: give it back with
 * {@code wallet.CreditRequested}, reason {@code audit.refund}, under the new {@code refundRequestId}.
 */
public record AuditRefundRequested(UUID eventId, Instant occurredAt, AuditId auditId, PlayerId playerId,
                                   RequestId refundRequestId, Money amount) implements DomainEvent {
}
