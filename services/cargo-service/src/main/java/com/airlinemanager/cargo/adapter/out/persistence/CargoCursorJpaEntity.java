package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code cargo_cursor}. Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "cargo_cursor")
class CargoCursorJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "next_game_day", nullable = false)
    private LocalDate nextGameDay;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CargoCursorJpaEntity() {
    }

    void apply(LocalDate nextGameDay, Instant updatedAt) {
        this.nextGameDay = nextGameDay;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    LocalDate getNextGameDay() { return nextGameDay; }
}
