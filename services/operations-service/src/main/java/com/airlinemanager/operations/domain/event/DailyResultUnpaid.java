package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/**
 * The wallet refused the day's loss; {@code amount} is carried into the next settled day. Published as
 * {@code operations.DailyResultUnpaid}. Round 9 (B1, additive): the day's {@code profit}, {@code revenue},
 * {@code costs}, {@code loanCharges} and {@code structuralProfit}. Round 10 (B1, additive): {@code payroll}.
 */
public record DailyResultUnpaid(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long amount,
                                String reason, long profit, long revenue, long costs, long loanCharges,
                                long structuralProfit, long payroll) implements DomainEvent {

    /** Without payroll (round 9 shape). */
    public DailyResultUnpaid(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long amount,
                             String reason, long profit, long revenue, long costs, long loanCharges,
                             long structuralProfit) {
        this(eventId, occurredAt, playerId, gameDay, amount, reason, profit, revenue, costs, loanCharges,
                structuralProfit, 0);
    }
}
