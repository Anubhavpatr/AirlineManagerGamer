package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;

/**
 * What wear and age are derived from (no ticking job, ADR 0011). All instants are real instants; the
 * {@link GameClock} turns real durations into game durations.
 *
 * @param bankedFlownMinutes game minutes flown since the last check, up to {@code segmentStartedAt}
 * @param segmentStartedAt   last assignment change, check or delivery: flying since then is derived
 *                           from the current assignment
 * @param ageStartedAt       delivery or last Check D: the age band counts from here
 * @param lastCheckAt        last completed check, or {@code null}
 */
public record WearState(long bankedFlownMinutes, Instant segmentStartedAt, Instant ageStartedAt, Instant lastCheckAt) {

    public static final String INVALID = "fleet.invalid_wear_state";

    public WearState {
        Preconditions.require(bankedFlownMinutes >= 0, INVALID, "Flown minutes must not be negative");
        Preconditions.requireNonNull(segmentStartedAt, INVALID, "segmentStartedAt is required");
        Preconditions.requireNonNull(ageStartedAt, INVALID, "ageStartedAt is required");
    }

    public static WearState newAt(Instant now) {
        return new WearState(0, now, now, null);
    }

    /** Game minutes flown since the last check, at real instant {@code now}. */
    public long flownMinutes(Assignment assignment, GameClock clock, Instant now) {
        if (assignment == null) {
            return bankedFlownMinutes;
        }
        long gameMinutes = clock.gameDurationBetween(segmentStartedAt, now).toMinutes();
        return Math.addExact(bankedFlownMinutes,
                Math.multiplyExact(assignment.weeklyMinutes(), gameMinutes) / RoundTrip.WEEK_MINUTES);
    }

    public int ageBand(GameClock clock, Instant now) {
        return WearRules.ageBand(clock.gameDurationBetween(ageStartedAt, now).toDays());
    }

    public long wearBasisPoints(Assignment assignment, GameClock clock, Instant now) {
        return WearRules.wearBasisPoints(flownMinutes(assignment, clock, now), ageBand(clock, now));
    }

    /** Banks what was flown so far and starts a new segment (the assignment changes at {@code now}). */
    public WearState rebank(Assignment current, GameClock clock, Instant now) {
        return new WearState(flownMinutes(current, clock, now), now, ageStartedAt, lastCheckAt);
    }

    /** Check A: no flown hours since the check. Check D: the age starts again too. */
    public WearState afterCheck(CheckType check, Instant now) {
        return new WearState(0, now, check == CheckType.D ? now : ageStartedAt, now);
    }
}
