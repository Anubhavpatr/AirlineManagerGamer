package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.cargo.domain.exception.RateChangeCooldownException;
import com.airlinemanager.cargo.domain.exception.RateOutOfRangeException;
import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Selling tonnes on one route (ADR 0044): the route's terms and its rate with its history. One per route seen in
 * {@code network.RouteOpened}, whether the player has unlocked cargo or not; {@code OPEN → CLOSED} on
 * {@code network.RouteClosed}. A close for a route never seen opened leaves a tombstone (closed, no airports), so a
 * late {@code RouteOpened} of it is ignored.
 *
 * <p>The rate starts at the reference rate. A change is free, applies from the next game day and is followed by a
 * cooldown of game time. It publishes nothing: no other context reads cargo rates.
 */
public final class CargoMarket extends AggregateRoot<RouteId> {

    public static final String INVALID = "cargo.invalid_market";
    /** Game time between two changes of a route's rate. */
    public static final Duration RATE_COOLDOWN = Duration.ofDays(1);

    private final RouteId routeId;
    private final PlayerId playerId;
    private final Iata from;
    private final Iata to;
    private final CargoTerms terms;
    private Instant rateChangedAt;
    private MarketStatus status;
    private final List<RatePeriod> history;

    private CargoMarket(RouteId routeId, PlayerId playerId, Iata from, Iata to, CargoTerms terms,
                        Instant rateChangedAt, MarketStatus status, List<RatePeriod> history) {
        this.routeId = Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.terms = Preconditions.requireNonNull(terms, INVALID, "terms are required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require((from == null) == (to == null), INVALID, "A market has both airports or none");
        Preconditions.require((from == null) == history.isEmpty(), INVALID, "Exactly a tombstone has no rate");
        Preconditions.require(status == MarketStatus.CLOSED || from != null, INVALID, "An open market has airports");
        this.from = from;
        this.to = to;
        this.rateChangedAt = rateChangedAt;
        this.history = new ArrayList<>(history);
        this.history.sort(Comparator.comparing(RatePeriod::effectiveFrom));
    }

    /** A route opened at game instant {@code gameNow}: the reference rate from that game day. */
    public static CargoMarket open(RouteId routeId, PlayerId playerId, Iata from, Iata to, CargoTerms terms,
                                   Instant gameNow) {
        return new CargoMarket(routeId, playerId, from, to, terms, null, MarketStatus.OPEN,
                List.of(new RatePeriod(GameCalendar.dayOf(gameNow), terms.referenceRate())));
    }

    /** A route closed before it was seen opened. */
    public static CargoMarket tombstone(RouteId routeId, PlayerId playerId) {
        return new CargoMarket(routeId, playerId, null, null,
                new CargoTerms(0, MarketSize.DEFAULT, MarketSize.DEFAULT), null, MarketStatus.CLOSED, List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    public static CargoMarket restore(RouteId routeId, PlayerId playerId, Iata from, Iata to, CargoTerms terms,
                                      Instant rateChangedAt, MarketStatus status, List<RatePeriod> history) {
        return new CargoMarket(routeId, playerId, from, to, terms, rateChangedAt, status, history);
    }

    /**
     * Sets a new rate at game instant {@code gameNow}; it applies from the next game day. The newest rate again
     * changes nothing (and starts no cooldown).
     *
     * @param newRate the rate, {@code null} when the request had no whole number
     * @return {@code true} if the rate changed
     * @throws RateOutOfRangeException     outside {@code [ceil(reference / 2), 2 × reference]}
     * @throws RateChangeCooldownException changed less than {@code cooldown} ago
     */
    public boolean changeRate(Long newRate, Duration cooldown, Instant gameNow) {
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        Preconditions.require(isOpen(), INVALID, "The market is closed");
        if (newRate == null || !terms.allows(newRate)) {
            throw new RateOutOfRangeException(newRate, terms.minRate(), terms.maxRate());
        }
        if (newRate == newest().rate()) {
            return false;
        }
        Optional<Instant> changeableAt = rateChangeableAt(cooldown, gameNow);
        if (changeableAt.isPresent()) {
            throw new RateChangeCooldownException(routeId, changeableAt.get());
        }
        history.add(new RatePeriod(GameCalendar.dayOf(gameNow).plusDays(1), newRate));
        rateChangedAt = gameNow;
        return true;
    }

    /** @return {@code true} if this closed the market; {@code false} if it was closed already */
    public boolean close() {
        if (status == MarketStatus.CLOSED) {
            return false;
        }
        status = MarketStatus.CLOSED;
        return true;
    }

    /** The rate in force on {@code day} (the first one for a day before it); empty for a tombstone. */
    public Optional<Long> rateOn(LocalDate day) {
        RatePeriod valid = history.isEmpty() ? null : history.get(0);
        for (RatePeriod p : history) {
            if (!p.effectiveFrom().isAfter(day)) {
                valid = p;
            }
        }
        return Optional.ofNullable(valid).map(RatePeriod::rate);
    }

    /** The rate that takes over after {@code day}, if one is set. */
    public Optional<Long> nextRateAfter(LocalDate day) {
        return Optional.ofNullable(newest()).filter(p -> p.effectiveFrom().isAfter(day)).map(RatePeriod::rate);
    }

    /** When the rate can change again, or empty when it can change now. */
    public Optional<Instant> rateChangeableAt(Duration cooldown, Instant gameNow) {
        return Optional.ofNullable(rateChangedAt).map(at -> at.plus(cooldown)).filter(at -> at.isAfter(gameNow));
    }

    /** The newest period, {@code null} for a tombstone. */
    private RatePeriod newest() {
        return history.isEmpty() ? null : history.get(history.size() - 1);
    }

    public boolean isOpen() {
        return status == MarketStatus.OPEN;
    }

    /** Closed without ever being seen open: no airports, no rate. */
    public boolean isTombstone() {
        return from == null;
    }

    public boolean isOwnedBy(PlayerId player) {
        return playerId.equals(player);
    }

    @Override
    public RouteId id() { return routeId; }
    public RouteId routeId() { return routeId; }
    public PlayerId playerId() { return playerId; }
    /** {@code null} for a tombstone, as {@link #to()}. */
    public Iata from() { return from; }
    public Iata to() { return to; }
    public CargoTerms terms() { return terms; }
    public Optional<Instant> rateChangedAt() { return Optional.ofNullable(rateChangedAt); }
    public MarketStatus status() { return status; }
    /** Oldest first. */
    public List<RatePeriod> history() { return List.copyOf(history); }
}
