package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code loan_charge} (round 9, V4). Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "loan_charge")
class LoanChargeJpaEntity {

    @Id
    @Column(name = "loan_id")
    private UUID loanId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "weekly_payment", nullable = false)
    private long weeklyPayment;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected LoanChargeJpaEntity() {
    }

    void apply(long weeklyPayment, String status, Instant changedAt) {
        this.weeklyPayment = weeklyPayment;
        this.status = status;
        this.changedAt = changedAt;
    }

    UUID getLoanId() { return loanId; }
    UUID getPlayerId() { return playerId; }
    long getWeeklyPayment() { return weeklyPayment; }
    String getStatus() { return status; }
    Instant getChangedAt() { return changedAt; }
}
