package com.airlinemanager.operations.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of {@code characteristic_allocation} (round 9, V4). Written natively (conditional upsert). */
@Entity
@Table(name = "characteristic_allocation")
class CharacteristicAllocationJpaEntity {

    @Embeddable
    static class Key implements Serializable {

        @Column(name = "player_id")
        private UUID playerId;

        @Column(name = "characteristic")
        private String characteristic;

        protected Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId)
                    && Objects.equals(characteristic, k.characteristic);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, characteristic);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "total", nullable = false)
    private int total;

    @Column(name = "allocated_at", nullable = false)
    private Instant allocatedAt;

    protected CharacteristicAllocationJpaEntity() {
    }

    String getCharacteristic() { return key.characteristic; }
    int getTotal() { return total; }
}
