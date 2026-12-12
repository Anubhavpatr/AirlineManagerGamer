package com.airlinemanager.research.adapter.out.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * JPA mapping of the {@code PlayerResearch} aggregate: the {@code player_research} root row and its
 * {@code research_progress} / {@code research_payment} children (element collections, written only
 * with the root, under its row lock). No {@code @Version} (ADR 0001).
 */
@Entity
@Table(name = "player_research")
class PlayerResearchJpaEntity implements Persistable<UUID> {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @ElementCollection
    @CollectionTable(name = "research_progress", joinColumns = @JoinColumn(name = "player_id"))
    private List<ResearchProgressEmbeddable> progress = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "research_payment", joinColumns = @JoinColumn(name = "player_id"))
    private List<ResearchPaymentEmbeddable> payments = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected PlayerResearchJpaEntity() {
    }

    static PlayerResearchJpaEntity newRow(UUID playerId, Instant createdAt) {
        PlayerResearchJpaEntity e = new PlayerResearchJpaEntity();
        e.playerId = playerId;
        e.createdAt = createdAt;
        e.isNew = true;
        return e;
    }

    void replaceChildren(List<ResearchProgressEmbeddable> newProgress, List<ResearchPaymentEmbeddable> newPayments) {
        progress.clear();
        progress.addAll(newProgress);
        payments.clear();
        payments.addAll(newPayments);
    }

    @Override
    public UUID getId() { return playerId; }

    @Override
    public boolean isNew() { return isNew; }

    Instant getCreatedAt() { return createdAt; }
    List<ResearchProgressEmbeddable> getProgress() { return progress; }
    List<ResearchPaymentEmbeddable> getPayments() { return payments; }
}
