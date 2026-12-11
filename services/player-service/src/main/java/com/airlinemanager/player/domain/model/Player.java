package com.airlinemanager.player.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.player.domain.event.PlayerCreated;
import com.airlinemanager.player.domain.event.PlayerProfileUpdated;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** The in-game persona of a user account. Same id as the user account. */
public final class Player extends AggregateRoot<PlayerId> {

    private static final String INVALID = "player.invalid_player";

    private final PlayerId id;
    private DisplayName displayName;
    private AvatarUrl avatarUrl; // nullable: no avatar chosen yet
    private final Rank rank;
    private final Instant createdAt;
    private Instant updatedAt;

    private Player(PlayerId id, DisplayName displayName, AvatarUrl avatarUrl, Rank rank,
                   Instant createdAt, Instant updatedAt) {
        this.id = Preconditions.requireNonNull(id, INVALID, "id is required");
        this.displayName = Preconditions.requireNonNull(displayName, INVALID, "displayName is required");
        this.avatarUrl = avatarUrl;
        this.rank = Preconditions.requireNonNull(rank, INVALID, "rank is required");
        this.createdAt = Preconditions.requireNonNull(createdAt, INVALID, "createdAt is required");
        this.updatedAt = Preconditions.requireNonNull(updatedAt, INVALID, "updatedAt is required");
    }

    /** Creates the player for a newly registered user account, at {@link Rank#INITIAL} with no avatar. */
    public static Player create(PlayerId id, DisplayName displayName, Instant now) {
        Player player = new Player(id, displayName, null, Rank.INITIAL, now, now);
        player.registerEvent(new PlayerCreated(UUID.randomUUID(), now, id, displayName, null, player.rank));
        return player;
    }

    /** Rehydrates from persistence. Records no events. */
    public static Player restore(PlayerId id, DisplayName displayName, AvatarUrl avatarUrl, Rank rank,
                                 Instant createdAt, Instant updatedAt) {
        return new Player(id, displayName, avatarUrl, rank, createdAt, updatedAt);
    }

    /**
     * Replaces the display name and avatar ({@code null} removes the avatar). Records
     * {@link PlayerProfileUpdated} only if something actually changed.
     */
    public void updateProfile(DisplayName newDisplayName, AvatarUrl newAvatarUrl, Instant now) {
        Preconditions.requireNonNull(newDisplayName, "player.invalid_display_name", "Display name is required");
        if (newDisplayName.equals(displayName) && Objects.equals(newAvatarUrl, avatarUrl)) {
            return;
        }
        this.displayName = newDisplayName;
        this.avatarUrl = newAvatarUrl;
        this.updatedAt = now;
        registerEvent(new PlayerProfileUpdated(UUID.randomUUID(), now, id, newDisplayName, newAvatarUrl));
    }

    @Override
    public PlayerId id() { return id; }
    public DisplayName displayName() { return displayName; }
    public Optional<AvatarUrl> avatarUrl() { return Optional.ofNullable(avatarUrl); }
    public Rank rank() { return rank; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
