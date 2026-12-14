package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** JPA mapping of the single {@code game_clock} row (id 1). No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "game_clock")
class GameClockJpaEntity {

    static final short ID = 1;

    @Id
    @Column(name = "id")
    private short id;

    @Column(name = "game_epoch", nullable = false)
    private Instant gameEpoch;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "speed", nullable = false)
    private int speed;

    @Column(name = "world_event_at", nullable = false)
    private Instant worldEventAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GameClockJpaEntity() {
    }

    static GameClockJpaEntity newRow() {
        GameClockJpaEntity e = new GameClockJpaEntity();
        e.id = ID;
        return e;
    }

    void apply(Instant gameEpoch, Instant startedAt, int speed, Instant worldEventAt, Instant updatedAt) {
        this.gameEpoch = gameEpoch;
        this.startedAt = startedAt;
        this.speed = speed;
        this.worldEventAt = worldEventAt;
        this.updatedAt = updatedAt;
    }

    Instant getGameEpoch() { return gameEpoch; }
    Instant getStartedAt() { return startedAt; }
    int getSpeed() { return speed; }
    Instant getWorldEventAt() { return worldEventAt; }
}
