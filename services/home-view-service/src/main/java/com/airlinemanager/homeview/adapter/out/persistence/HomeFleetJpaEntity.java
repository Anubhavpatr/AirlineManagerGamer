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

/** JPA mapping of {@code home_fleet}: one row per player. No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "home_fleet")
class HomeFleetJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "aircraft_count", nullable = false)
    private int aircraftCount;

    @Column(name = "unassigned_count", nullable = false)
    private int unassignedCount;

    /** ADR 0020. */
    @Column(name = "on_order", nullable = false)
    private int onOrder;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Transient
    private boolean isNew;

    protected HomeFleetJpaEntity() {
    }

    static HomeFleetJpaEntity newRow(UUID playerId) {
        HomeFleetJpaEntity e = new HomeFleetJpaEntity();
        e.playerId = playerId;
        e.isNew = true;
        return e;
    }

    void apply(int aircraftCount, int unassignedCount, int onOrder, Instant eventAt) {
        this.aircraftCount = aircraftCount;
        this.unassignedCount = unassignedCount;
        this.onOrder = onOrder;
        this.eventAt = eventAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    int getAircraftCount() { return aircraftCount; }
    int getUnassignedCount() { return unassignedCount; }
    int getOnOrder() { return onOrder; }
    Instant getEventAt() { return eventAt; }
}
