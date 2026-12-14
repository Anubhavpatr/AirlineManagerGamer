package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The Home screen's daily result for one player: the latest settled or unpaid game day of the
 * Operations context (CQRS projection of {@code operations.result.events.v1}, not an aggregate;
 * ADR 0023). Money in whole CASH.
 *
 * <ul>
 *   <li>{@code DailyResultSettled}: the day's {@code revenue}, {@code costs} and {@code profit};
 *       {@code unpaid} false.</li>
 *   <li>{@code DailyResultUnpaid}: the wallet could not take the day's loss. The event carries only
 *       the {@code amount} owed (a carried loss included), so {@code profit = −amount},
 *       {@code revenue} and {@code costs} are unknown ({@code null}), {@code unpaid} true.</li>
 * </ul>
 *
 * Only the latest game day is kept: an event for an older day than the stored one is stale, and on
 * the same day an event that occurred before the last applied one is stale too (replays). Duplicates
 * are the caller's inbox's job.
 *
 * <p>Round 9 (ADR 0031): an unpaid event with the additive fields fills {@code revenue}, {@code costs} and the
 * day's {@code profit}; and {@link #lastSevenDays()} keeps every day within the seven days ending at the newest
 * day seen (for one day the event that occurred last wins), so an older day can still fill the strip.
 */
public final class HomeOperations {

    private static final String INVALID = "home.invalid_operations";

    private final PlayerId playerId;
    private LocalDate gameDay;
    private Long revenue;
    private Long costs;
    private long profit;
    private boolean unpaid;
    private Instant eventAt;
    private final List<ResultDayEntry> days = new ArrayList<>();

    private HomeOperations(PlayerId playerId, LocalDate gameDay, Long revenue, Long costs, long profit,
                           boolean unpaid, Instant eventAt) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
        Preconditions.require((gameDay == null) == (eventAt == null), INVALID,
                "A projected day has both a game day and an event time");
        this.gameDay = gameDay;
        this.revenue = revenue;
        this.costs = costs;
        this.profit = profit;
        this.unpaid = unpaid;
        this.eventAt = eventAt;
    }

    public static final int STRIP_DAYS = 7;

    /** A player no daily result has been projected for yet. */
    public static HomeOperations empty(PlayerId playerId) {
        return new HomeOperations(playerId, null, null, null, 0, false, null);
    }

    public static HomeOperations restore(PlayerId playerId, LocalDate gameDay, Long revenue, Long costs, long profit,
                                         boolean unpaid, Instant eventAt) {
        Preconditions.requireNonNull(gameDay, INVALID, "Game day is required");
        return new HomeOperations(playerId, gameDay, revenue, costs, profit, unpaid, eventAt);
    }

    /** As {@link #restore(PlayerId, LocalDate, Long, Long, long, boolean, Instant)} with the stored strip days. */
    public static HomeOperations restore(PlayerId playerId, LocalDate gameDay, Long revenue, Long costs, long profit,
                                         boolean unpaid, Instant eventAt, List<ResultDayEntry> days) {
        HomeOperations o = restore(playerId, gameDay, revenue, costs, profit, unpaid, eventAt);
        o.days.addAll(days);
        o.days.sort(Comparator.comparing(ResultDayEntry::gameDay));
        return o;
    }

    /**
     * {@code operations.DailyResultSettled}: the day was paid (credit or debit) or needed no payment.
     *
     * @return {@code false} if stale (an older game day, or an earlier event of the same day)
     */
    public boolean settled(LocalDate day, long revenue, long costs, long profit, Instant occurredAt) {
        return settled(day, revenue, costs, profit, null, occurredAt);
    }

    /**
     * As {@link #settled(LocalDate, long, long, long, Instant)} with the round 9 {@code structuralProfit}
     * ({@code null} for older events).
     *
     * @return {@code false} if nothing changed (stale for the block and for the strip)
     */
    public boolean settled(LocalDate day, long revenue, long costs, long profit, Long structuralProfit,
                           Instant occurredAt) {
        boolean strip = recordDay(day, profit, structuralProfit, occurredAt);
        if (!isNewer(day, occurredAt)) {
            return strip;
        }
        this.gameDay = day;
        this.revenue = revenue;
        this.costs = costs;
        this.profit = profit;
        this.unpaid = false;
        this.eventAt = occurredAt;
        return true;
    }

    /**
     * {@code operations.DailyResultUnpaid}: the wallet refused to take {@code amount} for the day.
     *
     * @return {@code false} if stale
     */
    public boolean unpaid(LocalDate day, long amount, Instant occurredAt) {
        return unpaid(day, amount, null, null, null, null, occurredAt);
    }

    /**
     * As {@link #unpaid(LocalDate, long, Instant)} with the round 9 additive fields, each {@code null} when absent:
     * with them {@code revenue}, {@code costs} and the day's {@code profit} are shown; without {@code profit} the
     * day's profit is {@code −amount}.
     *
     * @return {@code false} if nothing changed
     */
    public boolean unpaid(LocalDate day, long amount, Long dayProfit, Long dayRevenue, Long dayCosts,
                          Long structuralProfit, Instant occurredAt) {
        Preconditions.require(amount >= 0, INVALID, "The unpaid amount must not be negative");
        long shownProfit = dayProfit != null ? dayProfit : -amount;
        boolean strip = recordDay(day, shownProfit, structuralProfit, occurredAt);
        if (!isNewer(day, occurredAt)) {
            return strip;
        }
        this.gameDay = day;
        this.revenue = dayRevenue != null && dayCosts != null ? dayRevenue : null;
        this.costs = dayRevenue != null && dayCosts != null ? dayCosts : null;
        this.profit = shownProfit;
        this.unpaid = true;
        this.eventAt = occurredAt;
        return true;
    }

    /** The strip: true if the day was added or replaced. */
    private boolean recordDay(LocalDate day, long dayProfit, Long structuralProfit, Instant occurredAt) {
        Preconditions.requireNonNull(day, INVALID, "Game day is required");
        Preconditions.requireNonNull(occurredAt, INVALID, "Event time is required");
        LocalDate newest = days.isEmpty() ? day : days.get(days.size() - 1).gameDay();
        if (!day.isAfter(newest.minusDays(STRIP_DAYS))) {
            return false;
        }
        Optional<ResultDayEntry> stored = days.stream().filter(d -> d.gameDay().equals(day)).findFirst();
        if (stored.isPresent()) {
            if (occurredAt.isBefore(stored.get().eventAt())) {
                return false;
            }
            days.remove(stored.get());
        }
        days.add(new ResultDayEntry(day, dayProfit, structuralProfit, occurredAt));
        days.sort(Comparator.comparing(ResultDayEntry::gameDay));
        LocalDate end = days.get(days.size() - 1).gameDay();
        days.removeIf(d -> !d.gameDay().isAfter(end.minusDays(STRIP_DAYS)));
        return true;
    }

    private boolean isNewer(LocalDate day, Instant occurredAt) {
        Preconditions.requireNonNull(day, INVALID, "Game day is required");
        Preconditions.requireNonNull(occurredAt, INVALID, "Event time is required");
        if (gameDay == null) {
            return true;
        }
        int byDay = day.compareTo(gameDay);
        return byDay > 0 || (byDay == 0 && !occurredAt.isBefore(eventAt));
    }

    public PlayerId playerId() { return playerId; }
    /** Empty until the first daily result. */
    public Optional<LocalDate> gameDay() { return Optional.ofNullable(gameDay); }
    /** Empty on an unpaid day (not known to Home). */
    public Optional<Long> revenue() { return Optional.ofNullable(revenue); }
    /** Empty on an unpaid day (not known to Home). */
    public Optional<Long> costs() { return Optional.ofNullable(costs); }
    public long profit() { return profit; }
    public boolean isUnpaid() { return unpaid; }
    public Optional<Instant> eventAt() { return Optional.ofNullable(eventAt); }
    /** The stored days of the seven ending at the newest day seen, oldest first (missing days are absent). */
    public List<ResultDayEntry> lastSevenDays() { return List.copyOf(days); }
}
