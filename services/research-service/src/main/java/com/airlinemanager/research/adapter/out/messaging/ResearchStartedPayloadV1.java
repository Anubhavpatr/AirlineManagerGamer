package com.airlinemanager.research.adapter.out.messaging;

/** Payload of {@code research.ResearchStarted} v1 (informational): ISO-8601 UTC, real time. */
public record ResearchStartedPayloadV1(String playerId, String researchId, String startedAt, String completesAt) {
}
