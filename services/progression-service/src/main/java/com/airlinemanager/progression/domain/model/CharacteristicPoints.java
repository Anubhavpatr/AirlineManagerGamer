package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.progression.domain.event.CharacteristicPointsAllocated;
import com.airlinemanager.progression.domain.exception.CharacteristicCapException;
import com.airlinemanager.progression.domain.exception.InvalidPointsException;
import com.airlinemanager.progression.domain.exception.PointsUnavailableException;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * A player's characteristic points (round 9 brief, A; ours): an unallocated pool filled by research grants and
 * the points allocated to each of the five passenger characteristics, in steps of {@value #STEP}, at most
 * {@value #CAP} per characteristic. An allocation is final. Research grants are made idempotent by the
 * {@code characteristic_grant} key, outside this aggregate.
 */
public final class CharacteristicPoints extends AggregateRoot<PlayerId> {

    public static final String INVALID = "progression.invalid_characteristic_points";
    public static final int STEP = 10;
    public static final int CAP = 300;

    private final PlayerId playerId;
    private long unallocated;
    private final EnumMap<Characteristic, Integer> allocated = new EnumMap<>(Characteristic.class);

    private CharacteristicPoints(PlayerId playerId, long unallocated, Map<Characteristic, Integer> allocated) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(unallocated >= 0, INVALID, "unallocated is never negative");
        this.unallocated = unallocated;
        for (Characteristic c : Characteristic.values()) {
            int points = allocated == null ? 0 : allocated.getOrDefault(c, 0);
            Preconditions.require(points >= 0 && points <= CAP, INVALID, "allocated points are 0.." + CAP);
            this.allocated.put(c, points);
        }
    }

    public static CharacteristicPoints empty(PlayerId playerId) {
        return new CharacteristicPoints(playerId, 0, Map.of());
    }

    public static CharacteristicPoints restore(PlayerId playerId, long unallocated,
                                               Map<Characteristic, Integer> allocated) {
        return new CharacteristicPoints(playerId, unallocated, allocated);
    }

    /** Adds a research grant to the pool (no event: the pool is private to this context). */
    public void grant(long points) {
        Preconditions.require(points > 0, INVALID, "a grant is positive");
        unallocated = Math.addExact(unallocated, points);
    }

    /**
     * Moves {@code points} from the pool to {@code characteristic} and records
     * {@code CharacteristicPointsAllocated} with the new total.
     */
    public void allocate(Characteristic characteristic, int points, Instant now) {
        Preconditions.requireNonNull(characteristic, INVALID, "characteristic is required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        if (points <= 0 || points % STEP != 0) {
            throw new InvalidPointsException("Points are allocated in positive steps of " + STEP + ", not " + points);
        }
        if (points > unallocated) {
            throw new PointsUnavailableException("Only " + unallocated + " points are unallocated");
        }
        int total = allocated.get(characteristic) + points;
        if (total > CAP) {
            throw new CharacteristicCapException(characteristic + " takes at most " + CAP + " points; "
                    + allocated.get(characteristic) + " are allocated");
        }
        unallocated -= points;
        allocated.put(characteristic, total);
        registerEvent(new CharacteristicPointsAllocated(UUID.randomUUID(), now, playerId, characteristic, points, total,
                unallocated, now));
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public long unallocated() { return unallocated; }
    public int allocated(Characteristic c) { return allocated.get(c); }
    public Map<Characteristic, Integer> allocated() { return Map.copyOf(allocated); }

    @Override
    public boolean equals(Object o) {
        return o instanceof CharacteristicPoints other && playerId.equals(other.playerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(playerId);
    }
}
