package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/** JPA mapping of {@code ranking_snapshot}. */
@Entity
@Table(name = "ranking_snapshot")
class RankingSnapshotJpaEntity {

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "players", nullable = false)
    private int players;

    @Column(name = "built_at", nullable = false)
    private Instant builtAt;

    protected RankingSnapshotJpaEntity() {
    }

    RankingSnapshotJpaEntity(LocalDate gameDay, int players, Instant builtAt) {
        this.gameDay = gameDay;
        this.players = players;
        this.builtAt = builtAt;
    }

    LocalDate getGameDay() { return gameDay; }
    int getPlayers() { return players; }
}
