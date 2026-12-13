package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code player_study_discount} (round 8, ADR 0028); the first row is inserted natively. */
@Entity
@Table(name = "player_study_discount")
class PlayerStudyDiscountJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "audit_percent", nullable = false)
    private short auditPercent;

    @Column(name = "simulation_percent", nullable = false)
    private short simulationPercent;

    @Column(name = "audit_completed_at")
    private Instant auditCompletedAt;

    @Column(name = "simulation_completed_at")
    private Instant simulationCompletedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PlayerStudyDiscountJpaEntity() {
    }

    void apply(int auditPercent, Instant auditCompletedAt, int simulationPercent, Instant simulationCompletedAt,
               Instant updatedAt) {
        this.auditPercent = (short) auditPercent;
        this.auditCompletedAt = auditCompletedAt;
        this.simulationPercent = (short) simulationPercent;
        this.simulationCompletedAt = simulationCompletedAt;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    short getAuditPercent() { return auditPercent; }
    short getSimulationPercent() { return simulationPercent; }
    Instant getAuditCompletedAt() { return auditCompletedAt; }
    Instant getSimulationCompletedAt() { return simulationCompletedAt; }
}
