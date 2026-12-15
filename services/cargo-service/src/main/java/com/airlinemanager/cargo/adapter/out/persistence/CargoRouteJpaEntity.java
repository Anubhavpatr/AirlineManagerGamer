package com.airlinemanager.cargo.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code cargo_route}. Inserted natively ({@code ON CONFLICT DO NOTHING}); terms never change. */
@Entity
@Table(name = "cargo_route")
class CargoRouteJpaEntity {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "from_iata")
    private String fromIata;

    @Column(name = "to_iata")
    private String toIata;

    @Column(name = "distance_km", nullable = false)
    private long distanceKm;

    @Column(name = "from_market_size", nullable = false)
    private int fromMarketSize;

    @Column(name = "to_market_size", nullable = false)
    private int toMarketSize;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "rate_changed_at")
    private Instant rateChangedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CargoRouteJpaEntity() {
    }

    void apply(String status, Instant rateChangedAt, Instant updatedAt) {
        this.status = status;
        this.rateChangedAt = rateChangedAt;
        this.updatedAt = updatedAt;
    }

    UUID getRouteId() { return routeId; }
    UUID getPlayerId() { return playerId; }
    String getFromIata() { return fromIata; }
    String getToIata() { return toIata; }
    long getDistanceKm() { return distanceKm; }
    int getFromMarketSize() { return fromMarketSize; }
    int getToMarketSize() { return toMarketSize; }
    String getStatus() { return status; }
    Instant getRateChangedAt() { return rateChangedAt; }
}
