package com.airlinemanager.player.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;
import com.airlinemanager.player.domain.model.Rank;

import java.time.Instant;
import java.util.UUID;

/** A player was created for a user account. {@code avatarUrl} may be null. */
public record PlayerCreated(
        UUID eventId,
        Instant occurredAt,
        PlayerId playerId,
        DisplayName displayName,
        AvatarUrl avatarUrl,
        Rank rank
) implements DomainEvent {
}
