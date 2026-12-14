package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of one {@code service_unlock} row (round 11, V6). Inserted natively, read only here. */
@Entity
@Immutable
@Table(name = "service_unlock")
class ServiceUnlockJpaEntity {

    @Embeddable
    static class Key implements Serializable {

        @Column(name = "player_id")
        private UUID playerId;

        @Column(name = "service_id")
        private String serviceId;

        @Column(name = "side")
        private String side;

        protected Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(serviceId, k.serviceId)
                    && Objects.equals(side, k.side);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, serviceId, side);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "research_id", nullable = false)
    private String researchId;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    protected ServiceUnlockJpaEntity() {
    }

    String getServiceId() { return key.serviceId; }
    String getSide() { return key.side; }
}
