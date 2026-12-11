package com.airlinemanager.player.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.player.domain.model.AvatarUrl;
import com.airlinemanager.player.domain.model.DisplayName;
import com.airlinemanager.player.domain.model.PlayerId;

import java.time.Instant;
import java.util.UUID;

/** The player's profile now has these values. {@code avatarUrl} null means no avatar. */
public record PlayerProfileUpdated(
        UUID eventId,
        Instant occurredAt,
        PlayerId playerId,
        DisplayName displayName,
        AvatarUrl avatarUrl
) implements DomainEvent {
}
