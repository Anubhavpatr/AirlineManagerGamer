package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code staffed_asset}. Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "staffed_asset")
@IdClass(StaffedAssetJpaEntity.Key.class)
class StaffedAssetJpaEntity {

    @Id
    @Column(name = "kind")
    private String kind;

    @Id
    @Column(name = "asset_id")
    private String assetId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "jobs", nullable = false)
    private int jobs;

    @Column(name = "removed", nullable = false)
    private boolean removed;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    protected StaffedAssetJpaEntity() {
    }

    void markRemoved(Instant now) {
        this.removed = true;
        this.changedAt = now;
    }

    String getKind() { return kind; }
    String getAssetId() { return assetId; }
    UUID getPlayerId() { return playerId; }
    int getJobs() { return jobs; }
    boolean isRemoved() { return removed; }
    Instant getChangedAt() { return changedAt; }

    /** The composite key {@code (kind, asset_id)}. */
    static class Key implements Serializable {

        private String kind;
        private String assetId;

        protected Key() {
        }

        Key(String kind, String assetId) {
            this.kind = kind;
            this.assetId = assetId;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(kind, k.kind) && Objects.equals(assetId, k.assetId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, assetId);
        }
    }
}
