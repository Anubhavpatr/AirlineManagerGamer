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

/** JPA mapping of one {@code spending_level_history} row (round 9, V3). Rows are only inserted. */
@Entity
@Table(name = "spending_level_history")
class SpendingLevelJpaEntity {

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

    @Column(name = "level", nullable = false)
    private short level;

    @Column(name = "changed_at_game", nullable = false)
    private Instant changedAtGame;

    protected SpendingLevelJpaEntity() {
    }

    SpendingLevelJpaEntity(UUID playerId, LocalDate effectiveFrom, int level, Instant changedAtGame) {
        this.key = new Key(playerId, effectiveFrom);
        this.level = (short) level;
        this.changedAtGame = changedAtGame;
    }

    UUID getPlayerId() { return key.playerId; }
    LocalDate getEffectiveFrom() { return key.effectiveFrom; }
    int getLevel() { return level; }
    Instant getChangedAtGame() { return changedAtGame; }
}
