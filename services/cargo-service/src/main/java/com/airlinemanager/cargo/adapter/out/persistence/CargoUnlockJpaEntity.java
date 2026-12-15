package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code cargo_unlock}, primary key {@code (player_id, ref)}. Inserted natively, never changed. */
@Entity
@Table(name = "cargo_unlock")
@IdClass(CargoUnlockJpaEntity.Key.class)
class CargoUnlockJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "ref")
    private String ref;

    @Column(name = "research_id", nullable = false)
    private String researchId;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    protected CargoUnlockJpaEntity() {
    }

    /** The composite key {@code (player_id, ref)}. */
    static class Key implements Serializable {

        private UUID playerId;
        private String ref;

        protected Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(ref, k.ref);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, ref);
        }
    }
}
