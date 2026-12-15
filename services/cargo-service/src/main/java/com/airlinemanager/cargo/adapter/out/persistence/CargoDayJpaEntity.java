package com.airlinemanager.cargo.adapter.out.persistence;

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

/** JPA mapping of {@code cargo_day}, primary key {@code (player_id, game_day)}. Only {@code status} ever changes. */
@Entity
@Table(name = "cargo_day")
@IdClass(CargoDayJpaEntity.Key.class)
class CargoDayJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "tonnes", nullable = false)
    private long tonnes;

    @Column(name = "revenue", nullable = false)
    private long revenue;

    @Column(name = "flight_costs", nullable = false)
    private long flightCosts;

    @Column(name = "service_cost", nullable = false)
    private long serviceCost;

    @Column(name = "net", nullable = false)
    private long net;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CargoDayJpaEntity() {
    }

    CargoDayJpaEntity(UUID playerId, LocalDate gameDay, long tonnes, long revenue, long flightCosts, long serviceCost,
                      long net, UUID requestId) {
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.tonnes = tonnes;
        this.revenue = revenue;
        this.flightCosts = flightCosts;
        this.serviceCost = serviceCost;
        this.net = net;
        this.requestId = requestId;
    }

    void apply(String status, Instant updatedAt) {
        this.status = status;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    LocalDate getGameDay() { return gameDay; }
    long getTonnes() { return tonnes; }
    long getRevenue() { return revenue; }
    long getFlightCosts() { return flightCosts; }
    long getServiceCost() { return serviceCost; }
    String getStatus() { return status; }
    UUID getRequestId() { return requestId; }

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
