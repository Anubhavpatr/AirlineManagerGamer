package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.StudyId;

import java.time.Instant;
import java.util.UUID;

/** The fee of a market study: {@code wallet.DebitRequested}, reason {@code route.study}. */
public record StudyPaymentRequested(UUID eventId, Instant occurredAt, StudyId studyId, PlayerId playerId, RequestId requestId, long amount) implements DomainEvent {
}
