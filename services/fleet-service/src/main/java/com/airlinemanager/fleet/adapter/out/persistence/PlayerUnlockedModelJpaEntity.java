package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of the {@code player_unlocked_model} replica; rows are inserted by a native {@code ON CONFLICT DO NOTHING}. */
@Entity
@Table(name = "player_unlocked_model")
@IdClass(PlayerUnlockedModelJpaEntity.Key.class)
class PlayerUnlockedModelJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "model_id")
    private String modelId;

    @Column(name = "research_id")
    private String researchId;

    @Column(name = "unlocked_at", nullable = false)
    private Instant unlockedAt;

    protected PlayerUnlockedModelJpaEntity() {
    }

    String getModelId() { return modelId; }

    /** Composite key {@code (player_id, model_id)}. */
    static class Key implements Serializable {
        private UUID playerId;
        private String modelId;

        Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(modelId, k.modelId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, modelId);
        }
    }
}
