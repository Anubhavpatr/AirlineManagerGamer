package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code training_request} (round 12, V2): a child of the workforce, written only under its row lock. */
@Entity
@Table(name = "training_request")
class TrainingRequestJpaEntity {

    @Id
    @Column(name = "request_id")
    private UUID requestId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "area", nullable = false)
    private String area;

    @Column(name = "step", nullable = false)
    private String step;

    @Column(name = "workers", nullable = false)
    private int workers;

    @Column(name = "cost", nullable = false)
    private long cost;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "trained", nullable = false)
    private int trained;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "refunded", nullable = false)
    private long refunded;

    protected TrainingRequestJpaEntity() {
    }

    @SuppressWarnings("java:S107")
    TrainingRequestJpaEntity(UUID requestId, UUID playerId, String area, String step, int workers, long cost,
                             Instant requestedAt) {
        this.requestId = requestId;
        this.playerId = playerId;
        this.area = area;
        this.step = step;
        this.workers = workers;
        this.cost = cost;
        this.requestedAt = requestedAt;
    }

    void apply(String status, Instant resolvedAt, int trained, UUID refundRequestId, long refunded) {
        this.status = status;
        this.resolvedAt = resolvedAt;
        this.trained = trained;
        this.refundRequestId = refundRequestId;
        this.refunded = refunded;
    }

    UUID getRequestId() { return requestId; }
    UUID getPlayerId() { return playerId; }
    String getArea() { return area; }
    String getStep() { return step; }
    int getWorkers() { return workers; }
    long getCost() { return cost; }
    String getStatus() { return status; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    int getTrained() { return trained; }
    UUID getRefundRequestId() { return refundRequestId; }
    long getRefunded() { return refunded; }
}
