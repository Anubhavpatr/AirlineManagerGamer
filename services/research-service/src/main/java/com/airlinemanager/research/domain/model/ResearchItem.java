package com.airlinemanager.research.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * One item of the research tree (reference data, ADR 0026). {@code cost} is in R$ (the wallet's
 * {@code RESEARCH_POINTS}); 0 means free (bonus research). {@code duration} is real time.
 *
 * @param prerequisites    items that must all be DONE first
 * @param requiresGeneral  the level rule, or {@code null}
 * @param effect           the effect as seeded; totals are recomputed at completion
 */
public record ResearchItem(ResearchId id, Track track, int level, ResearchKind kind, String name, long cost,
                           Duration duration, List<ResearchId> prerequisites, GeneralRequirement requiresGeneral,
                           Effect effect) {

    public static final String INVALID = "research.invalid_item";
    public static final int MAX_LEVEL = 4;

    public ResearchItem {
        Preconditions.requireNonNull(id, INVALID, "id is required");
        Preconditions.requireNonNull(track, INVALID, "track is required");
        Preconditions.requireNonNull(kind, INVALID, "kind is required");
        Preconditions.require(level >= 1 && level <= MAX_LEVEL, INVALID, "level must be 1 to " + MAX_LEVEL);
        Preconditions.require((track == Track.AIRCRAFT) == (kind == ResearchKind.AIRCRAFT), INVALID,
                "Exactly the aircraft track has aircraft items");
        Preconditions.require((track == Track.SERVICES) == (kind == ResearchKind.SERVICE), INVALID,
                "Exactly the services track has service items");
        Preconditions.require(kind != ResearchKind.FLEET || track == Track.GENERAL, INVALID,
                "Fleet purchasing items are general research");
        Preconditions.requireNonBlank(name, INVALID, "name is required");
        Preconditions.require(cost >= 0, INVALID, "cost is not negative");
        Preconditions.requireNonNull(duration, INVALID, "duration is required");
        Preconditions.require(!duration.isNegative() && !duration.isZero(), INVALID, "duration is positive");
        prerequisites = List.copyOf(Preconditions.requireNonNull(prerequisites, INVALID, "prerequisites are required"));
        Preconditions.require(!prerequisites.contains(id), INVALID, "An item is not its own prerequisite");
        Preconditions.requireNonNull(effect, INVALID, "effect is required");
    }

    public boolean isFree() {
        return cost == 0;
    }

    public boolean isBonus() {
        return kind.isBonus();
    }

    /** Counts toward the "n items of a general level" rule (not bonus, not fleet purchasing; round 11). */
    public boolean countsForLevel(int generalLevel) {
        return track == Track.GENERAL && kind.countsForLevel() && level == generalLevel;
    }

    public Optional<GeneralRequirement> generalRequirement() {
        return Optional.ofNullable(requiresGeneral);
    }
}
