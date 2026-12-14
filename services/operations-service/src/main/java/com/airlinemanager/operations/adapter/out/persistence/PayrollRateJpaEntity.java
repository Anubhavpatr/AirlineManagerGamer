package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code payroll_rate} (round 10, V5). Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "payroll_rate")
class PayrollRateJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "daily_payroll", nullable = false)
    private long dailyPayroll;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected PayrollRateJpaEntity() {
    }

    void apply(long dailyPayroll, Instant changedAt) {
        this.dailyPayroll = dailyPayroll;
        this.changedAt = changedAt;
    }

    UUID getPlayerId() { return playerId; }
    long getDailyPayroll() { return dailyPayroll; }
    Instant getChangedAt() { return changedAt; }
}
