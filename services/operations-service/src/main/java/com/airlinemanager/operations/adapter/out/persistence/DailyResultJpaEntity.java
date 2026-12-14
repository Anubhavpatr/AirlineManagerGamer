package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * JPA mapping of {@code daily_result} (id = the day's wallet request id) with its {@code route_day_line}
 * rows. The lines never change after the insert.
 */
@Entity
@Table(name = "daily_result")
class DailyResultJpaEntity {

    @Id
    @Column(name = "result_id")
    private UUID resultId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "game_day", nullable = false)
    private LocalDate gameDay;

    @Column(name = "revenue", nullable = false)
    private long revenue;

    @Column(name = "costs", nullable = false)
    private long costs;

    @Column(name = "profit", nullable = false)
    private long profit;

    @Column(name = "carried_loss", nullable = false)
    private long carriedLoss;

    /** Round 9 (V4): one seventh of the weekly loan payments at settlement; 0 for older rows. */
    @Column(name = "loan_charges", nullable = false)
    private long loanCharges;

    /** Round 10 (V5): the daily payroll at settlement; 0 for older rows. */
    @Column(name = "payroll", nullable = false)
    private long payroll;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "route_day_line", joinColumns = @JoinColumn(name = "result_id"))
    private List<RouteDayLineEmbeddable> lines = new ArrayList<>();

    protected DailyResultJpaEntity() {
    }

    DailyResultJpaEntity(UUID resultId, UUID playerId, LocalDate gameDay, long revenue, long costs, long profit,
                         long carriedLoss, long loanCharges, long payroll, String status, Instant computedAt,
                         Instant resolvedAt, List<RouteDayLineEmbeddable> lines) {
        this.loanCharges = loanCharges;
        this.payroll = payroll;
        this.resultId = resultId;
        this.playerId = playerId;
        this.gameDay = gameDay;
        this.revenue = revenue;
        this.costs = costs;
        this.profit = profit;
        this.carriedLoss = carriedLoss;
        this.status = status;
        this.computedAt = computedAt;
        this.resolvedAt = resolvedAt;
        this.lines.addAll(lines);
    }

    void resolve(String status, Instant resolvedAt) {
        this.status = status;
        this.resolvedAt = resolvedAt;
    }

    UUID getResultId() { return resultId; }
    UUID getPlayerId() { return playerId; }
    LocalDate getGameDay() { return gameDay; }
    long getCarriedLoss() { return carriedLoss; }
    long getLoanCharges() { return loanCharges; }
    long getPayroll() { return payroll; }
    String getStatus() { return status; }
    Instant getComputedAt() { return computedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    List<RouteDayLineEmbeddable> getLines() { return lines; }
}
