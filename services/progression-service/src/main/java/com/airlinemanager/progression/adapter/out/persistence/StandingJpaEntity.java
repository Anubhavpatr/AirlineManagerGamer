package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code standing}. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "standing")
class StandingJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "stars")
    private Short stars;

    @Column(name = "first_day")
    private LocalDate firstDay;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected StandingJpaEntity() {
    }

    StandingJpaEntity(UUID playerId) {
        this.playerId = playerId;
    }

    void apply(Integer stars, LocalDate firstDay, Instant updatedAt) {
        this.stars = stars == null ? null : stars.shortValue();
        this.firstDay = firstDay;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    Integer getStars() { return stars == null ? null : stars.intValue(); }
    LocalDate getFirstDay() { return firstDay; }
}
