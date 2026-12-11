package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.GameClock;

import java.util.Optional;

/** The cached clock settings of the World context (one row). */
public interface GameClockRepository {

    /** Empty until the first {@code world.GameWorldStarted} has been applied. */
    Optional<GameClock> find();

    /** Transaction-scoped lock that serialises updates of the cached settings. */
    void lockForProjection();

    void save(GameClock clock);

    /** The cached clock, or {@link GameClock#notStarted()} (no game time passes). */
    default GameClock current() {
        return find().orElse(GameClock.notStarted());
    }
}
