package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;

import java.time.Instant;
import java.util.UUID;

/** The R$ price of a research: {@code wallet.DebitRequested(RESEARCH_POINTS)}, reason {@code research.purchase}. */
public record ResearchPaymentRequested(UUID eventId, Instant occurredAt, PlayerId playerId, ResearchId researchId, RequestId requestId, long amount) implements DomainEvent {
}
