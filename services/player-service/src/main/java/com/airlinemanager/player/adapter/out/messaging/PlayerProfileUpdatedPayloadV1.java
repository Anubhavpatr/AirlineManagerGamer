package com.airlinemanager.player.adapter.out.messaging;

/**
 * Payload of {@code player.PlayerProfileUpdated} v1 on {@code player.player.events.v1}: the full
 * new profile, so consumers can upsert. {@code avatarUrl} null means the avatar was removed.
 */
public record PlayerProfileUpdatedPayloadV1(String playerId, String displayName, String avatarUrl) {
}
