package com.airlinemanager.research.application.service;

import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ResearchCursors;
import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.PlayerResearch;
import com.airlinemanager.research.domain.model.ResearchCursor;

import java.time.Instant;

/**
 * Opens a player's research profile and budget cursor if they are missing. Runs inside the caller's
 * transaction: takes the advisory xact lock {@code research.cursor:<playerId>} first, then checks and
 * inserts (primary keys as backstop). Used by the {@code PlayerCreated} listener and, lazily, by the
 * first start or Lab request (decision log, item 7).
 */
public class ProfileOpener {

    private final PlayerResearchRepository researches;
    private final ResearchCursors cursors;

    public ProfileOpener(PlayerResearchRepository researches, ResearchCursors cursors) {
        this.researches = researches;
        this.cursors = cursors;
    }

    /** @return {@code true} if anything was created */
    public boolean openIfAbsent(PlayerId playerId, Instant now) {
        researches.lockForCreation(playerId);
        boolean opened = false;
        if (researches.find(playerId).isEmpty()) {
            researches.insert(PlayerResearch.open(playerId, now));
            opened = true;
        }
        if (!cursors.exists(playerId)) {
            cursors.insert(ResearchCursor.fresh(playerId));
            opened = true;
        }
        return opened;
    }
}
