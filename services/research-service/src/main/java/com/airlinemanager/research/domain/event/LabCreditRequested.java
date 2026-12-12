package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The CASH side of a Lab conversion, after the R$ debit: {@code wallet.CreditRequested(CASH)}, reason {@code lab.convert}. */
public record LabCreditRequested(UUID eventId, Instant occurredAt, ConversionId conversionId, PlayerId playerId, RequestId requestId, long cash) implements DomainEvent {
}
