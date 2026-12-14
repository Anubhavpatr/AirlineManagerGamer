package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code hiring_request}: a child of the workforce, written only under the workforce row lock. */
@Entity
@Table(name = "hiring_request")
class HiringRequestJpaEntity {

    @Id
    @Column(name = "request_id")
    private UUID requestId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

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

    @Column(name = "hired", nullable = false)
    private int hired;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Column(name = "refunded", nullable = false)
    private long refunded;

    protected HiringRequestJpaEntity() {
    }

    HiringRequestJpaEntity(UUID requestId, UUID playerId, int workers, long cost, Instant requestedAt) {
        this.requestId = requestId;
        this.playerId = playerId;
        this.workers = workers;
        this.cost = cost;
        this.requestedAt = requestedAt;
    }

    void apply(String status, Instant resolvedAt, int hired, UUID refundRequestId, long refunded) {
        this.status = status;
        this.resolvedAt = resolvedAt;
        this.hired = hired;
        this.refundRequestId = refundRequestId;
        this.refunded = refunded;
    }

    UUID getRequestId() { return requestId; }
    UUID getPlayerId() { return playerId; }
    int getWorkers() { return workers; }
    long getCost() { return cost; }
    String getStatus() { return status; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    int getHired() { return hired; }
    UUID getRefundRequestId() { return refundRequestId; }
    long getRefunded() { return refunded; }
}
