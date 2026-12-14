package com.airlinemanager.homeview.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** JPA mapping of {@code home_result_day} (ADR 0031). */
@Entity
@Table(name = "home_result_day")
@IdClass(HomeResultDayJpaEntity.Key.class)
class HomeResultDayJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "game_day")
    private LocalDate gameDay;

    @Column(name = "profit", nullable = false)
    private long profit;

    @Column(name = "structural_profit")
    private Long structuralProfit;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    protected HomeResultDayJpaEntity() {
    }

    HomeResultDayJpaEntity(UUID playerId, LocalDate gameDay, long profit, Long structuralProfit, Instant eventAt) {
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.profit = profit;
        this.structuralProfit = structuralProfit;
        this.eventAt = eventAt;
    }

    LocalDate getGameDay() { return gameDay; }
    long getProfit() { return profit; }
    Long getStructuralProfit() { return structuralProfit; }
    Instant getEventAt() { return eventAt; }

    /** Composite key. */
    record Key(UUID playerId, LocalDate gameDay) implements Serializable {
        Key() {
            this(null, null);
        }
    }
}
