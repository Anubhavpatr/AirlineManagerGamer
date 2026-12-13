package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/**
 * The wallet refused the day's loss; {@code amount} is carried into the next settled day. Published as
 * {@code operations.DailyResultUnpaid}. Round 9 (B1, additive): the day's {@code profit}, {@code revenue},
 * {@code costs}, {@code loanCharges} and {@code structuralProfit}.
 */
public record DailyResultUnpaid(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long amount,
                                String reason, long profit, long revenue, long costs, long loanCharges,
                                long structuralProfit) implements DomainEvent {
}
