package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.ConversionId;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.util.UUID;

/** A Lab debit arrived after the conversion was cancelled: {@code wallet.CreditRequested(RESEARCH_POINTS)}, reason {@code research.refund}. */
public record LabRefundRequested(UUID eventId, Instant occurredAt, ConversionId conversionId, PlayerId playerId, RequestId refundRequestId, long rp) implements DomainEvent {
}
