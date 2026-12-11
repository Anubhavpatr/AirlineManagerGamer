package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.util.UUID;

/** JPA mapping of {@code route_replica}: Fleet's copy of a route. */
@Entity
@Table(name = "route_replica")
class RouteReplicaJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    @Column(name = "from_iata", length = 3)
    private String fromIata;

    @Column(name = "to_iata", length = 3)
    private String toIata;

    @Column(name = "distance_km", nullable = false)
    private long distanceKm;

    @Column(name = "status", nullable = false, length = 10)
    private String status;

    @Column(name = "from_runway_category")
    private Short fromRunwayCategory;

    @Column(name = "to_runway_category")
    private Short toRunwayCategory;

    @Transient
    private boolean isNew;

    protected RouteReplicaJpaEntity() {
    }

    static RouteReplicaJpaEntity newRow(UUID routeId, UUID playerId) {
        RouteReplicaJpaEntity e = new RouteReplicaJpaEntity();
        e.routeId = routeId;
        e.playerId = playerId;
        e.isNew = true;
        return e;
    }

    void apply(String fromIata, String toIata, long distanceKm, String status, Short fromRunwayCategory,
               Short toRunwayCategory) {
        this.fromIata = fromIata;
        this.toIata = toIata;
        this.distanceKm = distanceKm;
        this.status = status;
        this.fromRunwayCategory = fromRunwayCategory;
        this.toRunwayCategory = toRunwayCategory;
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
    long getDistanceKm() { return distanceKm; }
    String getStatus() { return status; }
    Short getFromRunwayCategory() { return fromRunwayCategory; }
    Short getToRunwayCategory() { return toRunwayCategory; }
}
