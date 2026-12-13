package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * A player's research discounts on studies, operations' replica of {@code research.ResearchCompleted}
 * {@code AUDIT_DISCOUNT_PERCENT} and {@code SIMULATION_DISCOUNT_PERCENT} effects (round 8, ADR 0028). The
 * effects carry the player's new <em>total</em>, so each kind keeps the larger total, and an effect completed
 * before the one already applied is ignored. Applying is idempotent and order-independent.
 */
public record StudyDiscounts(PlayerId playerId, StudyDiscount audit, Instant auditCompletedAt,
                             StudyDiscount simulation, Instant simulationCompletedAt) {

    public StudyDiscounts {
        Preconditions.requireNonNull(playerId, MarketStudy.INVALID, "playerId is required");
        Preconditions.requireNonNull(audit, MarketStudy.INVALID, "audit is required");
        Preconditions.requireNonNull(simulation, MarketStudy.INVALID, "simulation is required");
    }

    public static StudyDiscounts none(PlayerId playerId) {
        return new StudyDiscounts(playerId, StudyDiscount.NONE, null, StudyDiscount.NONE, null);
    }

    /** The audit total {@code percent} completed at {@code completedAt}; {@code this} when it changes nothing. */
    public StudyDiscounts withAudit(long percent, Instant completedAt) {
        StudyDiscount total = StudyDiscount.clamped(percent);
        if (!applies(total, completedAt, audit, auditCompletedAt)) {
            return this;
        }
        return new StudyDiscounts(playerId, total, completedAt, simulation, simulationCompletedAt);
    }

    /** The simulation total {@code percent} completed at {@code completedAt}; {@code this} when it changes nothing. */
    public StudyDiscounts withSimulation(long percent, Instant completedAt) {
        StudyDiscount total = StudyDiscount.clamped(percent);
        if (!applies(total, completedAt, simulation, simulationCompletedAt)) {
            return this;
        }
        return new StudyDiscounts(playerId, audit, auditCompletedAt, total, completedAt);
    }

    private static boolean applies(StudyDiscount total, Instant completedAt, StudyDiscount current,
                                   Instant currentCompletedAt) {
        Preconditions.requireNonNull(completedAt, MarketStudy.INVALID, "completedAt is required");
        if (currentCompletedAt != null && completedAt.isBefore(currentCompletedAt)) {
            return false; // older than what we have: never moves a total
        }
        return total.percent() > current.percent();
    }
}
