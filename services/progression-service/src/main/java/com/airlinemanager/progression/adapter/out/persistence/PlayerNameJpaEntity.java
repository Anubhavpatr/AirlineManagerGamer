package com.airlinemanager.progression.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** JPA mapping of {@code player_name} (read side; written by a native conditional upsert). */
@Entity
@Table(name = "player_name")
class PlayerNameJpaEntity {

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PlayerNameJpaEntity() {
    }

    UUID getPlayerId() { return playerId; }
    String getDisplayName() { return displayName; }
}
