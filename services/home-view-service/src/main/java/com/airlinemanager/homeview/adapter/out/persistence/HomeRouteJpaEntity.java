package com.airlinemanager.homeview.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code home_route}: one row per open route. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "home_route")
class HomeRouteJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "from_iata", nullable = false, length = 3)
    private String fromIata;

    @Column(name = "to_iata", nullable = false, length = 3)
    private String toIata;

    @Column(name = "from_lat", nullable = false)
    private double fromLat;

    @Column(name = "from_lon", nullable = false)
    private double fromLon;

    @Column(name = "to_lat", nullable = false)
    private double toLat;

    @Column(name = "to_lon", nullable = false)
    private double toLon;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Transient
    private boolean isNew;

    protected HomeRouteJpaEntity() {
    }

    static HomeRouteJpaEntity newRow(UUID routeId) {
        HomeRouteJpaEntity e = new HomeRouteJpaEntity();
        e.routeId = routeId;
        e.isNew = true;
        return e;
    }

    void apply(UUID playerId, String fromIata, String toIata, double fromLat, double fromLon,
               double toLat, double toLon, Instant eventAt) {
        this.playerId = playerId;
        this.fromIata = fromIata;
        this.toIata = toIata;
        this.fromLat = fromLat;
        this.fromLon = fromLon;
        this.toLat = toLat;
        this.toLon = toLon;
        this.eventAt = eventAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return routeId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    String getFromIata() { return fromIata; }
    String getToIata() { return toIata; }
    double getFromLat() { return fromLat; }
    double getFromLon() { return fromLon; }
    double getToLat() { return toLat; }
    double getToLon() { return toLon; }
    Instant getEventAt() { return eventAt; }
}
