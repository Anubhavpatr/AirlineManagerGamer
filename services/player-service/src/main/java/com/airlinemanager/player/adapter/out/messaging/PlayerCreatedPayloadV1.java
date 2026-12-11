package com.airlinemanager.player.adapter.out.messaging;

/**
 * Payload of {@code player.PlayerCreated} v1 on {@code player.player.events.v1}.
 * {@code avatarUrl} is null when the player has no avatar.
 */
public record PlayerCreatedPayloadV1(String playerId, String displayName, String avatarUrl, int rank) {
}
