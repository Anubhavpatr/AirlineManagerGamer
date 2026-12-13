package com.airlinemanager.progression.adapter.out.messaging;

/** Payloads v1 on {@code progression.standing.events.v1} (frozen, round 9 brief, A). Dates ISO, instants ISO UTC. */
public final class ProgressionPayloads {

    private ProgressionPayloads() {
    }

    /** {@code progression.StarsChanged} v1; {@code previousStars} {@code null} on the first recorded day. */
    public record StarsChangedPayloadV1(String playerId, String gameDay, int stars, Integer previousStars, String tier,
                                        long sevenDayAverage) {
    }

    /** {@code progression.RankRecorded} v1; {@code previousPosition} {@code null} when unranked the day before. */
    public record RankRecordedPayloadV1(String playerId, String gameDay, int position, Integer previousPosition,
                                        int players, long sevenDayAverage, int stars, String tier) {
    }

    /** {@code progression.CharacteristicPointsAllocated} v1; {@code total}: allocated to that characteristic now. */
    public record CharacteristicPointsAllocatedPayloadV1(String playerId, String characteristic, int points, int total,
                                                         long unallocated, String allocatedAt) {
    }
}
