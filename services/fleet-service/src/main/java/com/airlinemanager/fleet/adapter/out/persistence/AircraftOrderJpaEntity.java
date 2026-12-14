package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code aircraft_order} (V8, ADR 0039). */
@Entity
@Table(name = "aircraft_order")
class AircraftOrderJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "player_id", nullable = false, updatable = false)
    private UUID playerId;

    @Column(name = "model_id", nullable = false, updatable = false, length = 10)
    private String modelId;

    @Column(name = "economy", nullable = false, updatable = false)
    private int economy;

    @Column(name = "business", nullable = false, updatable = false)
    private int business;

    @Column(name = "first", nullable = false, updatable = false)
    private int first;

    @Column(name = "quantity", nullable = false, updatable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, updatable = false)
    private long unitPrice;

    @Column(name = "discount_bp", nullable = false, updatable = false)
    private int discountBp;

    @Column(name = "total", nullable = false, updatable = false)
    private long total;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "created", nullable = false)
    private int created;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "refund_request_id")
    private UUID refundRequestId;

    @Transient
    private boolean isNew;

    protected AircraftOrderJpaEntity() {
    }

    static AircraftOrderJpaEntity newRow(UUID orderId, UUID playerId, String modelId, int economy, int business,
                                         int first, int quantity, long unitPrice, int discountBp, long total,
                                         UUID requestId, Instant requestedAt) {
        AircraftOrderJpaEntity e = new AircraftOrderJpaEntity();
        e.orderId = orderId;
        e.playerId = playerId;
        e.modelId = modelId;
        e.economy = economy;
        e.business = business;
        e.first = first;
        e.quantity = quantity;
        e.unitPrice = unitPrice;
        e.discountBp = discountBp;
        e.total = total;
        e.requestId = requestId;
        e.requestedAt = requestedAt;
        e.isNew = true;
        return e;
    }

    void apply(String status, int created, Instant resolvedAt, UUID refundRequestId) {
        this.status = status;
        this.created = created;
        this.resolvedAt = resolvedAt;
        this.refundRequestId = refundRequestId;
    }

    @Override
    public UUID getId() {
        return orderId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @jakarta.persistence.PostLoad
    @jakarta.persistence.PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    UUID getOrderId() { return orderId; }
    UUID getPlayerId() { return playerId; }
    String getModelId() { return modelId; }
    int getEconomy() { return economy; }
    int getBusiness() { return business; }
    int getFirst() { return first; }
    int getQuantity() { return quantity; }
    long getUnitPrice() { return unitPrice; }
    int getDiscountBp() { return discountBp; }
    long getTotal() { return total; }
    UUID getRequestId() { return requestId; }
    String getStatus() { return status; }
    int getCreated() { return created; }
    Instant getRequestedAt() { return requestedAt; }
    Instant getResolvedAt() { return resolvedAt; }
    UUID getRefundRequestId() { return refundRequestId; }
}
