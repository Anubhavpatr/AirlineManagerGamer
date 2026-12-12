package com.airlinemanager.operations.application.port.out;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SettlementCursor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** {@code settlement_cursor} rows: the settlement job's work rows. */
public interface SettlementCursors {

    /** Advisory xact lock {@code operations.cursor:<playerId>} for the first insert. */
    void lockForCreation(PlayerId playerId);

    Optional<SettlementCursor> find(PlayerId playerId);

    void insert(SettlementCursor cursor);

    /**
     * Claim: players with {@code last_settled_game_day < lastCompleteDay} and an id after {@code after}
     * ({@code null}: from the start), ordered by id, at most {@code limit}, {@code FOR UPDATE SKIP LOCKED}.
     */
    List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit);

    /** The cursor row {@code FOR UPDATE SKIP LOCKED}: empty if absent or held by another transaction. */
    Optional<SettlementCursor> findForUpdateSkipLocked(PlayerId playerId);

    /** The cursor row {@code PESSIMISTIC_WRITE} (blocking). */
    Optional<SettlementCursor> findForUpdate(PlayerId playerId);

    void save(SettlementCursor cursor);
}
