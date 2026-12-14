package com.airlinemanager.progression.application.port.out;

import com.airlinemanager.progression.domain.model.PlayerId;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;

/** Display names replicated from the Player context (the only data shown about another player). */
public interface PlayerNames {

    /**
     * Stores the name unless a newer event already did (one conditional upsert).
     * @return {@code true} when the stored name changed
     */
    boolean upsert(PlayerId playerId, String displayName, Instant eventAt);

    Map<PlayerId, String> namesOf(Collection<PlayerId> players);
}
