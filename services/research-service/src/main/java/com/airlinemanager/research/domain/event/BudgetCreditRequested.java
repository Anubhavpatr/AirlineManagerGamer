package com.airlinemanager.research.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.RequestId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A game day's research budget: {@code wallet.CreditRequested(RESEARCH_POINTS)}, reason {@code research.budget}. */
public record BudgetCreditRequested(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay,
                                    RequestId requestId, long amount) implements DomainEvent {
}
