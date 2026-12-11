package com.airlinemanager.world.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.world.domain.event.GameWorldStarted;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The game world and its clock. Game time is derived, never stored: at the real instant
 * {@code startedAt} the game clock shows {@code gameEpoch}, and from then on it runs
 * {@code speed} times faster than real time.
 */
public final class GameWorld extends AggregateRoot<GameWorldId> {

    private static final String INVALID = "world.invalid_game_world";

    private final GameWorldId id;
    private final Instant gameEpoch;
    private final Instant startedAt;
    private final GameSpeed speed;

    private GameWorld(GameWorldId id, Instant gameEpoch, Instant startedAt, GameSpeed speed) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.gameEpoch = Preconditions.requireNonNull(gameEpoch, INVALID, "gameEpoch is required");
        this.startedAt = Preconditions.requireNonNull(startedAt, INVALID, "startedAt is required");
        this.speed = Preconditions.requireNonNull(speed, INVALID, "speed is required");
    }

    /** Starts the world's clock now at {@code gameEpoch} and records {@link GameWorldStarted}. */
    public static GameWorld start(GameWorldId id, Instant gameEpoch, GameSpeed speed, Instant now) {
        GameWorld world = new GameWorld(id, gameEpoch, now, speed);
        world.registerEvent(new GameWorldStarted(UUID.randomUUID(), now, id, gameEpoch, now, speed));
        return world;
    }

    /** Rehydration from persistence. Records no event. */
    public static GameWorld restore(GameWorldId id, Instant gameEpoch, Instant startedAt, GameSpeed speed) {
        return new GameWorld(id, gameEpoch, startedAt, speed);
    }

    /**
     * The game time at the real instant {@code realNow}: {@code gameEpoch + (realNow - startedAt) × speed}.
     * Before the start the clock stands at the epoch.
     */
    public Instant gameTimeAt(Instant realNow) {
        Preconditions.requireNonNull(realNow, INVALID, "realNow is required");
        if (!realNow.isAfter(startedAt)) {
            return gameEpoch;
        }
        return gameEpoch.plus(Duration.between(startedAt, realNow).multipliedBy(speed.factor()));
    }

    @Override
    public GameWorldId id() { return id; }

    public Instant gameEpoch() { return gameEpoch; }
    public Instant startedAt() { return startedAt; }
    public GameSpeed speed() { return speed; }
}
