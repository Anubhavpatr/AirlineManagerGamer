package com.airlinemanager.research.application.port.out;

import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchCursor;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** {@code research_cursor} rows: the budget job's work rows (inserted with the profile, same advisory lock). */
public interface ResearchCursors {

    boolean exists(PlayerId playerId);

    void insert(ResearchCursor cursor);

    /** Players after {@code after} never credited or credited before {@code today}, by id, {@code FOR UPDATE SKIP LOCKED}. */
    List<PlayerId> claimDueSkipLocked(PlayerId after, LocalDate today, int limit);

    /** The cursor {@code FOR UPDATE SKIP LOCKED}: empty if absent or held elsewhere. */
    Optional<ResearchCursor> findForUpdateSkipLocked(PlayerId playerId);

    void save(ResearchCursor cursor);
}
