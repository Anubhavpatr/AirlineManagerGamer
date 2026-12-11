package com.airlinemanager.world.application.port.out;

import com.airlinemanager.world.domain.model.GameWorld;
import com.airlinemanager.world.domain.model.GameWorldId;

import java.util.Optional;

public interface GameWorldRepository {

    Optional<GameWorld> findById(GameWorldId id);

    /**
     * Pessimistic lock for starting a world that has no row yet (ADR 0001): blocks while another
     * replica starts the same world. Call before {@link #findById(GameWorldId)} in the start use case.
     */
    void lockForStart(GameWorldId id);

    GameWorld save(GameWorld world);
}
