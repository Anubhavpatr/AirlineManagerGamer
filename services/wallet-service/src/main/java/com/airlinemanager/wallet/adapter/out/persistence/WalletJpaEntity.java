package com.airlinemanager.wallet.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * JPA mapping of {@code wallet} plus its {@code wallet_balance} rows (one per currency, keyed by
 * the currency name), cascaded from this aggregate entity. No {@code @Version}: locking is
 * pessimistic (ADR 0001).
 */
@Entity
@Table(name = "wallet")
class WalletJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "wallet_balance", joinColumns = @JoinColumn(name = "player_id"))
    @MapKeyColumn(name = "currency", length = 30)
    @Column(name = "amount", nullable = false)
    private Map<String, Long> balances = new HashMap<>();

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Id is the player id, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected WalletJpaEntity() {
    }

    static WalletJpaEntity newRow(UUID playerId, Instant openedAt) {
        WalletJpaEntity e = new WalletJpaEntity();
        e.playerId = playerId;
        e.openedAt = openedAt;
        e.isNew = true;
        return e;
    }

    /** Sets each balance in place, so Hibernate updates only the rows that changed. */
    void apply(Map<String, Long> newBalances, Instant updatedAt) {
        newBalances.forEach(balances::put);
        balances.keySet().retainAll(newBalances.keySet());
        this.updatedAt = updatedAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    Map<String, Long> getBalances() { return balances; }
    Instant getOpenedAt() { return openedAt; }
    Instant getUpdatedAt() { return updatedAt; }
}
