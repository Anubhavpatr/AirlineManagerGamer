package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of one {@code cargo_demand_penalty_history} row (round 13, V8). Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "cargo_demand_penalty_history")
class DemandPenaltyJpaEntity {

    @Embeddable
    static class Key implements Serializable {

        @Column(name = "player_id")
        private UUID playerId;

        @Column(name = "effective_from_game_day")
        private LocalDate effectiveFrom;

        protected Key() {
        }

        Key(UUID playerId, LocalDate effectiveFrom) {
            this.playerId = playerId;
            this.effectiveFrom = effectiveFrom;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId)
                    && Objects.equals(effectiveFrom, k.effectiveFrom);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, effectiveFrom);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "penalty_bp", nullable = false)
    private int penaltyBp;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected DemandPenaltyJpaEntity() {
    }

    void apply(int penaltyBp, Instant changedAt) {
        this.penaltyBp = penaltyBp;
        this.changedAt = changedAt;
    }

    UUID getPlayerId() { return key.playerId; }
    LocalDate getEffectiveFrom() { return key.effectiveFrom; }
    int getPenaltyBp() { return penaltyBp; }
    Instant getChangedAt() { return changedAt; }
}
