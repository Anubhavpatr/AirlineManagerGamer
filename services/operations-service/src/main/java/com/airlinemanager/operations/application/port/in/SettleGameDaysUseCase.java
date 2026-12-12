package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Settlement of complete game days (ADR 0017), driven by the {@code operations.settlement} job: claim
 * due players in batches, then one mini transaction per player and game day.
 */
public interface SettleGameDaysUseCase {

    /** At most this many players per claim (ADR 0019). */
    int MAX_BATCH = 25;

    /** The last complete game day by the cached clock; empty while the game has not started. */
    Optional<LocalDate> lastCompleteGameDay();

    /** Short transaction: claims due players after {@code after} ({@code null}: from the start), {@code FOR UPDATE SKIP LOCKED}. */
    List<PlayerId> claimDue(PlayerId after, LocalDate lastCompleteDay, int limit);

    /**
     * One mini transaction: locks the player's cursor ({@code SKIP LOCKED}), re-checks it in the domain,
     * then skips the days beyond the catch-up limit or settles the next day.
     */
    DayOutcome settleNext(PlayerId playerId, LocalDate lastCompleteDay);
}
