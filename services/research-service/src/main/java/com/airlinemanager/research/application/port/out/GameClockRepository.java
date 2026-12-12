package com.airlinemanager.research.application.port.out;

import com.airlinemanager.research.domain.model.GameClock;

import java.util.Optional;

/** The cached clock settings of the World context (one row). */
public interface GameClockRepository {

    /** Empty until the first {@code world.GameWorldStarted} has been applied. */
    Optional<GameClock> find();

    /** Transaction-scoped advisory lock that serialises updates of the cached settings. */
    void lockForProjection();

    void save(GameClock clock);

    /** The cached clock, or {@link GameClock#notStarted()}. */
    default GameClock current() {
        return find().orElse(GameClock.notStarted());
    }
}
