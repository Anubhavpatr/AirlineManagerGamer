package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The Home screen's standing block for one player (round 9, ADR 0031): stars, tier and seven-day average from
 * {@code progression.StarsChanged}, position and players from {@code progression.RankRecorded}, and the positions
 * of the last {@value #POSITIONS} snapshots. A CQRS projection, not an aggregate. Newest game day wins; on the
 * same day the event that occurred last wins. A {@code RankRecorded} before any {@code StarsChanged} also fills
 * the stars from its own fields.
 */
public final class HomeStanding {

    public static final int POSITIONS = 7;
    private static final String INVALID = "home.invalid_standing";

    private final PlayerId playerId;
    private int stars;
    private String tier;
    private long sevenDayAverage;
    private LocalDate gameDay;
    private Instant starsEventAt;
    private Integer position;
    private Integer players;
    private LocalDate rankGameDay;
    private Instant rankEventAt;
    private final List<RankPosition> positions = new ArrayList<>();

    private HomeStanding(PlayerId playerId) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
    }

    public static HomeStanding empty(PlayerId playerId) {
        return new HomeStanding(playerId);
    }

    public static HomeStanding restore(PlayerId playerId, int stars, String tier, long sevenDayAverage,
                                       LocalDate gameDay, Instant starsEventAt, Integer position, Integer players,
                                       LocalDate rankGameDay, Instant rankEventAt, List<RankPosition> positions) {
        HomeStanding s = new HomeStanding(playerId);
        s.stars = stars;
        s.tier = Preconditions.requireNonNull(tier, INVALID, "tier is required");
        s.sevenDayAverage = sevenDayAverage;
        s.gameDay = Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        s.starsEventAt = starsEventAt;
        s.position = position;
        s.players = players;
        s.rankGameDay = rankGameDay;
        s.rankEventAt = rankEventAt;
        s.positions.addAll(positions);
        s.positions.sort(Comparator.comparing(RankPosition::gameDay));
        return s;
    }

    /** @return {@code false} if stale */
    public boolean starsChanged(LocalDate day, int stars, String tier, long sevenDayAverage, Instant occurredAt) {
        requireEvent(day, occurredAt);
        if (starsEventAt != null && !newer(day, occurredAt, gameDay, starsEventAt)) {
            return false;
        }
        applyStars(day, stars, tier, sevenDayAverage);
        this.starsEventAt = occurredAt;
        return true;
    }

    /** @return {@code false} if nothing changed */
    public boolean rankRecorded(LocalDate day, int position, int players, long sevenDayAverage, int stars,
                                String tier, Instant occurredAt) {
        requireEvent(day, occurredAt);
        Preconditions.require(position >= 1 && players >= position, INVALID, "position is 1..players");
        boolean changed = recordPosition(day, position, occurredAt);
        if (rankEventAt == null || newer(day, occurredAt, rankGameDay, rankEventAt)) {
            this.position = position;
            this.players = players;
            this.rankGameDay = day;
            this.rankEventAt = occurredAt;
            changed = true;
        }
        if (starsEventAt == null && (gameDay == null || !day.isBefore(gameDay))) {
            applyStars(day, stars, tier, sevenDayAverage);
            changed = true;
        }
        return changed;
    }

    private boolean recordPosition(LocalDate day, int position, Instant occurredAt) {
        LocalDate newest = positions.isEmpty() ? day : positions.get(positions.size() - 1).gameDay();
        if (!day.isAfter(newest.minusDays(POSITIONS))) {
            return false;
        }
        Optional<RankPosition> stored = positions.stream().filter(p -> p.gameDay().equals(day)).findFirst();
        if (stored.isPresent()) {
            if (occurredAt.isBefore(stored.get().eventAt())) {
                return false;
            }
            positions.remove(stored.get());
        }
        positions.add(new RankPosition(day, position, occurredAt));
        positions.sort(Comparator.comparing(RankPosition::gameDay));
        LocalDate end = positions.get(positions.size() - 1).gameDay();
        positions.removeIf(p -> !p.gameDay().isAfter(end.minusDays(POSITIONS)));
        return true;
    }

    private void applyStars(LocalDate day, int stars, String tier, long sevenDayAverage) {
        Preconditions.require(stars >= 0 && stars <= 10, INVALID, "stars are 0..10");
        this.stars = stars;
        this.tier = Preconditions.requireNonNull(tier, INVALID, "tier is required");
        this.sevenDayAverage = sevenDayAverage;
        this.gameDay = day;
    }

    private static boolean newer(LocalDate day, Instant at, LocalDate storedDay, Instant storedAt) {
        int byDay = day.compareTo(storedDay);
        return byDay > 0 || (byDay == 0 && !at.isBefore(storedAt));
    }

    private static void requireEvent(LocalDate day, Instant occurredAt) {
        Preconditions.requireNonNull(day, INVALID, "Game day is required");
        Preconditions.requireNonNull(occurredAt, INVALID, "Event time is required");
    }

    /** True once a progression event was projected (the block is shown). */
    public boolean isKnown() { return gameDay != null; }
    public PlayerId playerId() { return playerId; }
    public int stars() { return stars; }
    public String tier() { return tier; }
    public long sevenDayAverage() { return sevenDayAverage; }
    public Optional<LocalDate> gameDay() { return Optional.ofNullable(gameDay); }
    public Optional<Instant> starsEventAt() { return Optional.ofNullable(starsEventAt); }
    public Optional<Integer> position() { return Optional.ofNullable(position); }
    public Optional<Integer> players() { return Optional.ofNullable(players); }
    public Optional<LocalDate> rankGameDay() { return Optional.ofNullable(rankGameDay); }
    public Optional<Instant> rankEventAt() { return Optional.ofNullable(rankEventAt); }
    /** Oldest first. */
    public List<RankPosition> positions() { return List.copyOf(positions); }

    /** One snapshot's position. */
    public record RankPosition(LocalDate gameDay, int position, Instant eventAt) {
    }
}
