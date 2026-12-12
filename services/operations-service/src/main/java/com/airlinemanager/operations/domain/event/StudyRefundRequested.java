package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.StudyId;

import java.time.Instant;
import java.util.UUID;

/** A study's fee arrived after it was cancelled: {@code wallet.CreditRequested}, reason {@code study.refund}. */
public record StudyRefundRequested(UUID eventId, Instant occurredAt, StudyId studyId, PlayerId playerId, RequestId refundRequestId, long amount) implements DomainEvent {
}
