package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** The R$ side of a Lab conversion: {@code wallet.DebitRequested(RESEARCH_POINTS)}, reason {@code lab.convert}. */
public record LabDebitRequested(UUID eventId, Instant occurredAt, ConversionId conversionId, PlayerId playerId, RequestId requestId, long rp) implements DomainEvent {
}
