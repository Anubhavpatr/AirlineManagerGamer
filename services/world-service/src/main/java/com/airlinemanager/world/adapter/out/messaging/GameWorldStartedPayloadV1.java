package com.airlinemanager.world.adapter.out.messaging;

/**
 * Payload of {@code world.GameWorldStarted} v1 on {@code world.world.events.v1}. Instants are
 * ISO-8601 UTC strings. Game time at real instant {@code t} is
 * {@code gameEpoch + (t - startedAt) × speed}.
 *
 * @param worldId   the world's id ({@code main})
 * @param gameEpoch game time shown when the clock started, e.g. {@code 2066-01-01T00:00:00Z}
 * @param startedAt real instant the clock started
 * @param speed     game seconds per real second
 */
public record GameWorldStartedPayloadV1(String worldId, String gameEpoch, String startedAt, int speed) {
}
