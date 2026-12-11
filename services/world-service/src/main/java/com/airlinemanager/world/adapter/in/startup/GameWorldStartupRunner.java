package com.airlinemanager.world.adapter.in.startup;

import com.airlinemanager.world.application.port.in.StartGameWorldCommand;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase;
import com.airlinemanager.world.domain.model.GameSpeed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Starts the game clock on start-up from {@code app.world.epoch} and {@code app.world.speed}, if
 * no replica has started it before. Once started, the world keeps its settings: changing the
 * configuration later does not change a running clock (ADR 0005).
 */
@Component
class GameWorldStartupRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GameWorldStartupRunner.class);

    private final StartGameWorldUseCase startGameWorld;
    private final Instant epoch;
    private final int speed;

    GameWorldStartupRunner(StartGameWorldUseCase startGameWorld,
                           @Value("${app.world.epoch}") Instant epoch,
                           @Value("${app.world.speed}") int speed) {
        this.startGameWorld = startGameWorld;
        this.epoch = epoch;
        this.speed = speed;
    }

    @Override
    public void run(ApplicationArguments args) {
        var outcome = startGameWorld.startIfAbsent(new StartGameWorldCommand(epoch, new GameSpeed(speed)));
        log.info("Game world: {} (configured epoch {}, speed {})", outcome, epoch, speed);
    }
}
