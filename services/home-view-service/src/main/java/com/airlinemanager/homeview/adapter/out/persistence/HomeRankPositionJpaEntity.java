package com.airlinemanager.homeview.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code home_rank_position} (ADR 0031). */
@Entity
@Table(name = "home_rank_position")
@IdClass(HomeRankPositionJpaEntity.Key.class)
class HomeRankPositionJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    protected HomeRankPositionJpaEntity() {
    }

    HomeRankPositionJpaEntity(UUID playerId, LocalDate gameDay, int position, Instant eventAt) {
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.position = position;
        this.eventAt = eventAt;
    }

    LocalDate getGameDay() { return gameDay; }
    int getPosition() { return position; }
    Instant getEventAt() { return eventAt; }

    /** Composite key. */
    record Key(UUID playerId, LocalDate gameDay) implements Serializable {
        Key() {
            this(null, null);
        }
    }
}
