package com.airlinemanager.progression.application.port.in;

import java.time.LocalDate;
import java.util.Optional;

/** The ranking job's work: one snapshot per call, one mini transaction. */
public interface BuildRankingUseCase {

    boolean clockStarted();

    /**
     * Claims the cursor and builds the next due snapshot. @return the day built (or found already built), empty
     * when nothing is due or another replica holds the cursor
     */
    Optional<Built> buildNext();

    /**
     * @param players entries written ({@code null} when the snapshot already existed: only the cursor moved)
     * @param skipped older game days skipped before this one (at most one day is caught up)
     */
    record Built(LocalDate gameDay, Integer players, long skipped) {
    }
}
