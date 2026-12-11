package com.airlinemanager.player.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA mapping of {@code player}. Not the domain model: {@link PlayerPersistenceAdapter} maps it to
 * and from {@code Player}. No {@code @Version}: locking is pessimistic (ADR 0001).
 */
@Entity
@Table(name = "player")
class PlayerJpaEntity implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "display_name", nullable = false, length = 50)
    private String displayName;

    @Column(name = "avatar_url", length = 500)
    private String avatarUrl;

    @Column(name = "rank", nullable = false)
    private int rank;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Ids come from the user account, so tell Spring Data when to persist instead of merge. */
    @Transient
    private boolean isNew;

    protected PlayerJpaEntity() {
    }

    static PlayerJpaEntity newRow(UUID id) {
        PlayerJpaEntity e = new PlayerJpaEntity();
        e.id = id;
        e.isNew = true;
        return e;
    }

    void apply(String displayName, String avatarUrl, int rank, Instant createdAt, Instant updatedAt) {
        this.displayName = displayName;
        this.avatarUrl = avatarUrl;
        this.rank = rank;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() { return id; }

    @Override
    public boolean isNew() { return isNew; }

    String getDisplayName() { return displayName; }
    String getAvatarUrl() { return avatarUrl; }
    int getRank() { return rank; }
    Instant getCreatedAt() { return createdAt; }
    Instant getUpdatedAt() { return updatedAt; }
}
