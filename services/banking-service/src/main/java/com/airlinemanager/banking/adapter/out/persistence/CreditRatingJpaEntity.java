package com.airlinemanager.banking.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code credit_rating} (round 12); rows are created by a native insert-if-absent. No {@code @Version}. */
@Entity
@Table(name = "credit_rating")
class CreditRatingJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "score", nullable = false)
    private int score;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CreditRatingJpaEntity() {
    }

    void apply(int score, Instant updatedAt) {
        this.score = score;
        this.updatedAt = updatedAt;
    }

    UUID getPlayerId() { return playerId; }
    int getScore() { return score; }
    Instant getUpdatedAt() { return updatedAt; }
}
