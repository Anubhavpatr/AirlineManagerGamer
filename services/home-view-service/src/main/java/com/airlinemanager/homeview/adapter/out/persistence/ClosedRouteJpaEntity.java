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

/** JPA mapping of {@code home_route_closed}: the tombstone of a closed route (ADR 0009). */
@Entity
@Table(name = "home_route_closed")
class ClosedRouteJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Transient
    private boolean isNew;

    protected ClosedRouteJpaEntity() {
    }

    static ClosedRouteJpaEntity newRow(UUID routeId) {
        ClosedRouteJpaEntity e = new ClosedRouteJpaEntity();
        e.routeId = routeId;
        e.isNew = true;
        return e;
    }

    void apply(UUID playerId, Instant eventAt) {
        this.playerId = playerId;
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
    Instant getEventAt() { return eventAt; }
}
