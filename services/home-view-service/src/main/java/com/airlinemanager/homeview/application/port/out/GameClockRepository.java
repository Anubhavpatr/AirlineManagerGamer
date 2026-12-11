package com.airlinemanager.homeview.application.port.out;

import com.airlinemanager.homeview.domain.model.GameClock;

import java.util.Optional;

/** The single cached game clock row. */
public interface GameClockRepository {

    Optional<GameClock> find();

    /** Pessimistic lock on the clock row, which may not exist yet (advisory lock, ADR 0001). */
    void lockForProjection();

    GameClock save(GameClock clock);
}
