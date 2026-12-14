package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code payroll_day}, primary key {@code (player_id, game_day)}. */
@Entity
@Table(name = "payroll_day")
@IdClass(PayrollDayJpaEntity.Key.class)
class PayrollDayJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    protected PayrollDayJpaEntity() {
    }

    PayrollDayJpaEntity(UUID playerId, LocalDate gameDay, UUID requestId, long amount, Instant requestedAt) {
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.requestId = requestId;
        this.amount = amount;
        this.requestedAt = requestedAt;
    }

    void apply(String status, Instant resolvedAt) {
        this.status = status;
        this.resolvedAt = resolvedAt;
    }

    UUID getPlayerId() { return playerId; }
    LocalDate getGameDay() { return gameDay; }
    UUID getRequestId() { return requestId; }
    long getAmount() { return amount; }
    String getStatus() { return status; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }

    /** The composite key {@code (player_id, game_day)}. */
    static class Key implements Serializable {

        private UUID playerId;
        private LocalDate gameDay;

        protected Key() {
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
