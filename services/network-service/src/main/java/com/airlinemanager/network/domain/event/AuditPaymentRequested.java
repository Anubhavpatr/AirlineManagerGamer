package com.airlinemanager.network.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The audit fee must be taken from the wallet: {@code wallet.DebitRequested}, reason {@code route.audit}. */
public record AuditPaymentRequested(UUID eventId, Instant occurredAt, AuditId auditId, PlayerId playerId,
                                    RequestId requestId, Money amount) implements DomainEvent {
}
