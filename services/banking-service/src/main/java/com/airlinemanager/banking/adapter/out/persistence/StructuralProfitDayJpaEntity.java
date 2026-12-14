package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of the {@code structural_profit_day} replica (round 12); rows are inserted by a native insert-if-absent. */
@Entity
@Table(name = "structural_profit_day")
@IdClass(StructuralProfitDayJpaEntity.Key.class)
class StructuralProfitDayJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "structural_profit", nullable = false)
    private long structuralProfit;

    protected StructuralProfitDayJpaEntity() {
    }

    long getStructuralProfit() { return structuralProfit; }

    /** Composite key {@code (player_id, game_day)}. */
    static class Key implements Serializable {
        private UUID playerId;
        private LocalDate gameDay;

        Key() {
        }

        Key(UUID playerId, LocalDate gameDay) {
            this.playerId = playerId;
            this.gameDay = gameDay;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(gameDay, k.gameDay);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, gameDay);
        }
    }
}
