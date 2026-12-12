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
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code home_operations}: one row per player (ADR 0023). No {@code @Version} (ADR 0001). */
@Entity
@Table(name = "home_operations")
class HomeOperationsJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "game_day", nullable = false)
    private LocalDate gameDay;

    /** Null on an unpaid day. */
    @Column(name = "revenue")
    private Long revenue;

    /** Null on an unpaid day. */
    @Column(name = "costs")
    private Long costs;

    @Column(name = "profit", nullable = false)
    private long profit;

    @Column(name = "unpaid", nullable = false)
    private boolean unpaid;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Transient
    private boolean isNew;

    protected HomeOperationsJpaEntity() {
    }

    static HomeOperationsJpaEntity newRow(UUID playerId) {
        HomeOperationsJpaEntity e = new HomeOperationsJpaEntity();
        e.playerId = playerId;
        e.isNew = true;
        return e;
    }

    void apply(LocalDate gameDay, Long revenue, Long costs, long profit, boolean unpaid, Instant eventAt) {
        this.gameDay = gameDay;
        this.revenue = revenue;
        this.costs = costs;
        this.profit = profit;
        this.unpaid = unpaid;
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

    LocalDate getGameDay() { return gameDay; }
    Long getRevenue() { return revenue; }
    Long getCosts() { return costs; }
    long getProfit() { return profit; }
    boolean isUnpaid() { return unpaid; }
    Instant getEventAt() { return eventAt; }
}
