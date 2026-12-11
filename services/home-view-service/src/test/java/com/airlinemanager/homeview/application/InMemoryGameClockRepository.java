package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.domain.model.GameClock;

import java.util.Optional;

/** In-memory {@link GameClockRepository} for application tests without Spring. */
public class InMemoryGameClockRepository implements GameClockRepository {

    public GameClock clock;
    public int locks;
    public int saves;

    @Override
    public Optional<GameClock> find() {
        return Optional.ofNullable(clock);
    }

    @Override
    public void lockForProjection() {
        locks++;
    }

    @Override
    public GameClock save(GameClock clock) {
        saves++;
        this.clock = clock;
        return clock;
    }
}
