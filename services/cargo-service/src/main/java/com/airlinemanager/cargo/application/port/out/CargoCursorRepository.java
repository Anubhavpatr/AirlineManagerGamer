package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.CargoCursor;
import com.airlinemanager.cargo.domain.model.PlayerId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** The settlement job's work rows, one per player who may use cargo. */
public interface CargoCursorRepository {

    /** @return {@code false} if the player already has a cursor */
    boolean insertIfAbsent(CargoCursor cursor);

    /**
     * Up to {@code limit} players after {@code after} (by player id, {@code null}: from the start) with a complete
     * game day to settle; rows locked elsewhere are skipped.
     */
    List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate lastCompleteDay, int limit);

    /** Locks the player's cursor; empty when it is locked elsewhere (or absent). */
    Optional<CargoCursor> findForUpdateSkipLocked(PlayerId playerId);

    void save(CargoCursor cursor);
}
