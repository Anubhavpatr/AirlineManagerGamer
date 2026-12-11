package com.airlinemanager.world.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;

/** JPA mapping of the single {@code game_world} row. No {@code @Version}: locking is pessimistic (ADR 0001). */
@Entity
@Table(name = "game_world")
class GameWorldJpaEntity implements Persistable<String> {

    @Id
    @Column(name = "id", length = 20)
    private String id;

    @Column(name = "game_epoch", nullable = false)
    private Instant gameEpoch;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "speed", nullable = false)
    private int speed;

    /** The id is assigned, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected GameWorldJpaEntity() {
    }

    static GameWorldJpaEntity newRow(String id, Instant gameEpoch, Instant startedAt, int speed) {
        GameWorldJpaEntity e = new GameWorldJpaEntity();
        e.id = id;
        e.gameEpoch = gameEpoch;
        e.startedAt = startedAt;
        e.speed = speed;
        e.isNew = true;
        return e;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public String getId() { return id; }

    @Override
    public boolean isNew() { return isNew; }

    Instant getGameEpoch() { return gameEpoch; }
    Instant getStartedAt() { return startedAt; }
    int getSpeed() { return speed; }
}
