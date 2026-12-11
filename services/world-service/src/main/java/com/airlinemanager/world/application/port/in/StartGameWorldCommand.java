package com.airlinemanager.world.application.port.in;

import com.airlinemanager.world.domain.model.GameSpeed;

import java.time.Instant;
import java.util.Objects;

/** Settings for the world's clock, from configuration ({@code app.world.epoch}, {@code app.world.speed}). */
public record StartGameWorldCommand(Instant gameEpoch, GameSpeed speed) {

    public StartGameWorldCommand {
        Objects.requireNonNull(gameEpoch, "gameEpoch");
        Objects.requireNonNull(speed, "speed");
    }
}
