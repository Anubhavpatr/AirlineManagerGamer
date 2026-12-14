package com.airlinemanager.operations.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.time.Instant;
import java.util.UUID;

/**
 * A game day's result was paid out or collected (or was zero). Published as {@code operations.DailyResultSettled}.
 * {@code passengers}: both legs; {@code routes}: route lines of the day. Round 9 (B1, additive):
 * {@code loanCharges} and {@code structuralProfit = profit − loanCharges}. Round 10 (B1, additive): {@code payroll};
 * {@code structuralProfit = profit − loanCharges − payroll}.
 */
public record DailyResultSettled(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long revenue,
                                 long costs, long profit, long passengers, int routes, long loanCharges,
                                 long structuralProfit, long payroll) implements DomainEvent {

    /** Without payroll (round 9 shape). */
    public DailyResultSettled(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long revenue,
                              long costs, long profit, long passengers, int routes, long loanCharges,
                              long structuralProfit) {
        this(eventId, occurredAt, playerId, gameDay, revenue, costs, profit, passengers, routes, loanCharges,
                structuralProfit, 0);
    }

    /** Without loan charges (round 7 shape): {@code structuralProfit = profit}. */
    public DailyResultSettled(UUID eventId, Instant occurredAt, PlayerId playerId, LocalDate gameDay, long revenue,
                              long costs, long profit, long passengers, int routes) {
        this(eventId, occurredAt, playerId, gameDay, revenue, costs, profit, passengers, routes, 0, profit, 0);
    }
}
