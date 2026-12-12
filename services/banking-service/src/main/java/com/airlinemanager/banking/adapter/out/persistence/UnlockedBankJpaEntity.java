package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** JPA mapping of the {@code unlocked_bank} replica; rows are inserted by a native {@code ON CONFLICT DO NOTHING}. */
@Entity
@Table(name = "unlocked_bank")
@IdClass(UnlockedBankJpaEntity.Key.class)
class UnlockedBankJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Id
    @Column(name = "bank_id")
    private String bankId;

    @Column(name = "research_id")
    private String researchId;

    @Column(name = "unlocked_at", nullable = false)
    private Instant unlockedAt;

    protected UnlockedBankJpaEntity() {
    }

    String getBankId() { return bankId; }

    /** Composite key {@code (player_id, bank_id)}. */
    static class Key implements Serializable {
        private UUID playerId;
        private String bankId;

        Key() {
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key k && Objects.equals(playerId, k.playerId) && Objects.equals(bankId, k.bankId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(playerId, bankId);
        }
    }
}
