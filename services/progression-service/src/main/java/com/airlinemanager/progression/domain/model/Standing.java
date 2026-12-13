package com.airlinemanager.progression.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.progression.domain.event.StarsChanged;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's standing (round 9 brief, A): the structural profit of the last 14 recorded game days, the
 * stars of the current seven-day average (ending at the newest stored day) and the first day ever recorded
 * (a ranking tie-break).
 *
 * <p>{@link #recordDay}: idempotent per day (a newer event for a stored day wins only if it carries
 * {@code structuralProfit} and the stored one did not), days older than the 14-day window are ignored, the
 * stars are recomputed and {@code StarsChanged} is recorded on the first recorded day and on every change.
 */
public final class Standing extends AggregateRoot<PlayerId> {

    public static final String INVALID = "progression.invalid_standing";
    public static final int WINDOW_DAYS = 14;

    private final PlayerId playerId;
    private final List<StandingDay> days;
    private Integer stars;
    private LocalDate firstDay;

    private Standing(PlayerId playerId, List<StandingDay> days, Integer stars, LocalDate firstDay) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.days = new ArrayList<>(Preconditions.requireNonNull(days, INVALID, "days are required"));
        Preconditions.require(this.days.size() <= WINDOW_DAYS, INVALID, "at most 14 days are kept");
        Preconditions.require(this.days.stream().map(StandingDay::gameDay).distinct().count() == this.days.size(),
                INVALID, "one entry per day");
        Preconditions.require(stars == null || (stars >= 0 && stars <= StarRules.MAX_STARS), INVALID, "stars 0..10");
        Preconditions.require((stars == null) == this.days.isEmpty() && (firstDay == null) == this.days.isEmpty(),
                INVALID, "a standing with days has stars and a first day");
        this.days.sort(Comparator.comparing(StandingDay::gameDay));
        this.stars = stars;
        this.firstDay = firstDay;
    }

    /** A standing with no day yet (the first {@link #recordDay} records {@code StarsChanged}). */
    public static Standing start(PlayerId playerId) {
        return new Standing(playerId, List.of(), null, null);
    }

    public static Standing restore(PlayerId playerId, List<StandingDay> days, Integer stars, LocalDate firstDay) {
        return new Standing(playerId, days, stars, firstDay);
    }

    /** What {@link #recordDay} did. */
    public enum Outcome { RECORDED, REPLACED, DUPLICATE_DAY, TOO_OLD }

    public Outcome recordDay(LocalDate gameDay, long structuralProfit, boolean structural, StarRules rules, Instant now) {
        Preconditions.requireNonNull(gameDay, INVALID, "gameDay is required");
        Preconditions.requireNonNull(rules, INVALID, "rules are required");
        Preconditions.requireNonNull(now, INVALID, "now is required");
        Optional<LocalDate> newest = newestDay();
        if (newest.isPresent() && !gameDay.isAfter(newest.get().minusDays(WINDOW_DAYS))) {
            return Outcome.TOO_OLD;
        }
        Optional<StandingDay> stored = days.stream().filter(d -> d.gameDay().equals(gameDay)).findFirst();
        Outcome outcome;
        if (stored.isPresent()) {
            if (!structural || stored.get().structural()) {
                return Outcome.DUPLICATE_DAY;
            }
            days.remove(stored.get());
            outcome = Outcome.REPLACED;
        } else {
            outcome = Outcome.RECORDED;
        }
        days.add(new StandingDay(gameDay, structuralProfit, structural));
        days.sort(Comparator.comparing(StandingDay::gameDay));
        LocalDate end = days.get(days.size() - 1).gameDay();
        days.removeIf(d -> !d.gameDay().isAfter(end.minusDays(WINDOW_DAYS)));
        if (firstDay == null || gameDay.isBefore(firstDay)) {
            firstDay = gameDay;
        }
        long average = sevenDayAverage();
        int newStars = rules.starsFor(average);
        Integer previous = stars;
        stars = newStars;
        if (previous == null || previous != newStars) {
            registerEvent(new StarsChanged(UUID.randomUUID(), now, playerId, end, newStars, previous,
                    Tier.of(newStars), average));
        }
        return outcome;
    }

    /** The average ending at the newest stored day; 0 before the first day. */
    public long sevenDayAverage() {
        return newestDay().map(end -> SevenDays.averageEnding(days, end)).orElse(0L);
    }

    public Optional<LocalDate> newestDay() {
        return days.isEmpty() ? Optional.empty() : Optional.of(days.get(days.size() - 1).gameDay());
    }

    public int starsOrZero() {
        return stars == null ? 0 : stars;
    }

    @Override
    public PlayerId id() { return playerId; }
    public PlayerId playerId() { return playerId; }
    public List<StandingDay> days() { return List.copyOf(days); }
    public Optional<Integer> stars() { return Optional.ofNullable(stars); }
    public Optional<LocalDate> firstDay() { return Optional.ofNullable(firstDay); }

    @Override
    public boolean equals(Object o) {
        return o instanceof Standing other && playerId.equals(other.playerId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(playerId);
    }
}
