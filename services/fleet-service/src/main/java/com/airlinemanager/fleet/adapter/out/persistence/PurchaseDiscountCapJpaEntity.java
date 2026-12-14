package com.airlinemanager.fleet.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of the {@code purchase_discount_cap} replica (V8, ADR 0039); first rows come from a native insert. */
@Entity
@Table(name = "purchase_discount_cap")
class PurchaseDiscountCapJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "cap_bp", nullable = false)
    private int capBp;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected PurchaseDiscountCapJpaEntity() {
    }

    void apply(int capBp, Instant completedAt) {
        this.capBp = capBp;
        this.completedAt = completedAt;
    }

    UUID getPlayerId() { return playerId; }
    int getCapBp() { return capBp; }
    Instant getCompletedAt() { return completedAt; }
}
