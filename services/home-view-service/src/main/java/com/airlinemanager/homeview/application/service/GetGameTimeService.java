package com.airlinemanager.homeview.application.service;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.domain.model.GameTime;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Optional;

/** Computes game time at read time from the cached clock settings; no call to world-service. */
public class GetGameTimeService implements GetGameTimeQuery {

    private final GameClockRepository clocks;
    private final Clock clock;

    public GetGameTimeService(GameClockRepository clocks, Clock clock) {
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<GameTime> getGameTime() {
        return clocks.find().map(c -> c.timeAt(clock.instant()));
    }
}
