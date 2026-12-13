package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code standing_day}. */
@Entity
@Table(name = "standing_day")
@IdClass(StandingDayJpaEntity.Key.class)
class StandingDayJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "structural_profit", nullable = false)
    private long structuralProfit;

    @Column(name = "structural", nullable = false)
    private boolean structural;

    protected StandingDayJpaEntity() {
    }

    StandingDayJpaEntity(UUID playerId, LocalDate gameDay, long structuralProfit, boolean structural) {
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.structuralProfit = structuralProfit;
        this.structural = structural;
    }

    void apply(long structuralProfit, boolean structural) {
        this.structuralProfit = structuralProfit;
        this.structural = structural;
    }

    UUID getPlayerId() { return playerId; }
    LocalDate getGameDay() { return gameDay; }
    long getStructuralProfit() { return structuralProfit; }
    boolean isStructural() { return structural; }

    /** Composite key. */
    record Key(UUID playerId, LocalDate gameDay) implements Serializable {
        Key() {
            this(null, null);
        }
    }
}
