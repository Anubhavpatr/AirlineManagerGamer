package com.airlinemanager.world.application.service;

import com.airlinemanager.world.application.port.in.GameClockView;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.domain.exception.GameWorldNotStartedException;
import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

public class GetGameClockService implements GetGameClockQuery {

    private final GameWorldRepository worlds;
    private final Clock clock;

    public GetGameClockService(GameWorldRepository worlds, Clock clock) {
        this.worlds = worlds;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public GameClockView getClock() {
        GameWorld world = worlds.findById(GameWorldId.MAIN).orElseThrow(GameWorldNotStartedException::new);
        return new GameClockView(world.gameTimeAt(clock.instant()), world.speed().factor());
    }
}
