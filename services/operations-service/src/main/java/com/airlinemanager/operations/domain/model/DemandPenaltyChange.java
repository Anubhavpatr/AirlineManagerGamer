package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One row of Operations' replica of the passenger demand penalty of a player's cargo services (round 13 brief U-d,
 * ADR 0045; not an aggregate), from {@code cargo.CargoServicesChanged} v1: {@code penaltyBp} basis points apply from
 * {@code effectiveFrom} (the game day after the change) until the player's next row. For the same day the newer
 * {@code changedAt} wins.
 */
public record DemandPenaltyChange(PlayerId playerId, LocalDate effectiveFrom, int penaltyBp, Instant changedAt) {

    public static final String INVALID = "operations.invalid_demand_penalty";
    public static final int MAX_PENALTY_BP = 400;

    public DemandPenaltyChange {
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(effectiveFrom, INVALID, "effectiveFrom is required");
        Preconditions.requireNonNull(changedAt, INVALID, "changedAt is required");
        Preconditions.require(penaltyBp >= 0 && penaltyBp <= MAX_PENALTY_BP, INVALID,
                "the demand penalty must be 0 to " + MAX_PENALTY_BP + " basis points, not " + penaltyBp);
    }

    /** The day a change made at game instant {@code changedAtGame} applies from: the next game day. */
    public static LocalDate effectiveFrom(Instant changedAtGame) {
        return GameCalendar.dayOf(changedAtGame).plusDays(1);
    }

    /** Whether {@code other} (same player and day) should replace this row: only a newer change does. */
    public boolean isReplacedBy(DemandPenaltyChange other) {
        return other.changedAt().isAfter(changedAt);
    }
}
