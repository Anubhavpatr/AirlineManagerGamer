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

/** JPA mapping of one {@code training_points_history} row (round 12, V7). Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "training_points_history")
class TrainingPointsJpaEntity {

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

    @Column(name = "value_for_money", nullable = false)
    private int valueForMoney;

    @Column(name = "comfort", nullable = false)
    private int comfort;

    @Column(name = "reliability", nullable = false)
    private int reliability;

    @Column(name = "onboard_experience", nullable = false)
    private int onboardExperience;

    @Column(name = "extras", nullable = false)
    private int extras;

    @Column(name = "safety", nullable = false)
    private int safety;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected TrainingPointsJpaEntity() {
    }

    @SuppressWarnings("java:S107")
    void apply(int valueForMoney, int comfort, int reliability, int onboardExperience, int extras, int safety,
               Instant changedAt) {
        this.valueForMoney = valueForMoney;
        this.comfort = comfort;
        this.reliability = reliability;
        this.onboardExperience = onboardExperience;
        this.extras = extras;
        this.safety = safety;
        this.changedAt = changedAt;
    }

    UUID getPlayerId() { return key.playerId; }
    LocalDate getEffectiveFrom() { return key.effectiveFrom; }
    int getValueForMoney() { return valueForMoney; }
    int getComfort() { return comfort; }
    int getReliability() { return reliability; }
    int getOnboardExperience() { return onboardExperience; }
    int getExtras() { return extras; }
    int getSafety() { return safety; }
    Instant getChangedAt() { return changedAt; }
}
