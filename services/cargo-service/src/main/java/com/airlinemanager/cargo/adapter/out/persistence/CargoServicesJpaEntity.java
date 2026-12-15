package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code cargo_services}: the lock row of a player's six services. */
@Entity
@Table(name = "cargo_services")
class CargoServicesJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CargoServicesJpaEntity() {
    }

    CargoServicesJpaEntity(UUID playerId, Instant updatedAt) {
        this.playerId = playerId;
        this.updatedAt = updatedAt;
    }

    void touch(Instant now) {
        this.updatedAt = now;
    }

    UUID getPlayerId() { return playerId; }
}
