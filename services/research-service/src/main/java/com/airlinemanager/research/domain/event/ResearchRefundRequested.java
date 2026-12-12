package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;
import com.airlinemanager.research.domain.model.ResearchId;

import java.time.Instant;
import java.util.UUID;

/** A purchase debit arrived after its payment timed out: {@code wallet.CreditRequested(RESEARCH_POINTS)}, reason {@code research.refund}. */
public record ResearchRefundRequested(UUID eventId, Instant occurredAt, PlayerId playerId, ResearchId researchId, RequestId refundRequestId, long amount) implements DomainEvent {
}
