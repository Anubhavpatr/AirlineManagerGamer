package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** The settlement job's steps: read the clock, claim players, settle one day per player. */
public interface SettleCargoDaysUseCase {

    int MAX_BATCH = 25;

    /** Yesterday in game time; empty until the game clock has started. */
    Optional<LocalDate> lastCompleteGameDay();

    /** Players with a day to settle, after {@code after} by id ({@code null}: from the start), at most {@code limit}. */
    List<PlayerId> claimDue(PlayerId after, LocalDate lastCompleteDay, int limit);

    /** Settles the player's due day in its own transaction. */
    DayOutcome settleNext(PlayerId playerId, LocalDate lastCompleteDay);

    /**
     * @param day     the settled day, {@code null} unless {@code SETTLED}
     * @param skipped       older days that got no result
     * @param unknownRoutes flown routes cargo has not seen opened: they earn and cost nothing
     */
    record DayOutcome(Kind kind, LocalDate day, long net, long skipped, int unknownRoutes) {

        /** {@code BUSY}: the player's cursor is locked elsewhere. */
        public enum Kind { SETTLED, BUSY, NOTHING_DUE }

        public static DayOutcome of(Kind kind) {
            return new DayOutcome(kind, null, 0, 0, 0);
        }
    }
}
