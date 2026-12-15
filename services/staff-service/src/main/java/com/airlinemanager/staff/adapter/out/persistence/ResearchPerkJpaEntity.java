package com.airlinemanager.staff.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code research_perk} (round 13, V3). Inserted natively ({@code ON CONFLICT DO NOTHING}). */
@Entity
@Table(name = "research_perk")
class ResearchPerkJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "hiring_discount_percent", nullable = false)
    private int hiringDiscountPercent;

    @Column(name = "training_discount_percent", nullable = false)
    private int trainingDiscountPercent;

    @Column(name = "manager_cover_bonus", nullable = false)
    private int managerCoverBonus;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ResearchPerkJpaEntity() {
    }

    void apply(int hiringDiscountPercent, int trainingDiscountPercent, int managerCoverBonus, Instant updatedAt) {
        this.hiringDiscountPercent = hiringDiscountPercent;
        this.trainingDiscountPercent = trainingDiscountPercent;
        this.managerCoverBonus = managerCoverBonus;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    int getHiringDiscountPercent() { return hiringDiscountPercent; }
    int getTrainingDiscountPercent() { return trainingDiscountPercent; }
    int getManagerCoverBonus() { return managerCoverBonus; }
    Instant getUpdatedAt() { return updatedAt; }
}
