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

/** JPA mapping of {@code home_hub}: one row per opened hub (ADR 0014). No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "home_hub")
class HomeHubJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "hub_id")
    private UUID hubId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "iata", nullable = false, length = 3)
    private String iata;

    @Column(name = "latitude", nullable = false)
    private double latitude;

    @Column(name = "longitude", nullable = false)
    private double longitude;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Transient
    private boolean isNew;

    protected HomeHubJpaEntity() {
    }

    static HomeHubJpaEntity newRow(UUID hubId) {
        HomeHubJpaEntity e = new HomeHubJpaEntity();
        e.hubId = hubId;
        e.isNew = true;
        return e;
    }

    void apply(UUID playerId, String iata, double latitude, double longitude, Instant eventAt) {
        this.playerId = playerId;
        this.iata = iata;
        this.latitude = latitude;
        this.longitude = longitude;
        this.eventAt = eventAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return hubId; }

    @Override
    public boolean isNew() { return isNew; }

    UUID getPlayerId() { return playerId; }
    String getIata() { return iata; }
    double getLatitude() { return latitude; }
    double getLongitude() { return longitude; }
    Instant getEventAt() { return eventAt; }
}
