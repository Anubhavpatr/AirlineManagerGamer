package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.AggregateRoot;
import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.operations.domain.event.FaresChanged;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.RouteClosedException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Selling seats on one route (ADR 0017): the airport pair's market terms and the fares, with their
 * history. One per route seen in {@code network.RouteOpened}; {@code OPEN → CLOSED} on
 * {@code network.RouteClosed}. A close for a route never seen opened leaves a tombstone (closed, no
 * airports, no fares), so a late {@code RouteOpened} of it is ignored.
 *
 * <p>Fares start at the reference fares. A change applies from the next game day ({@code fares_history})
 * and is followed by a cooldown of game time. Fare changes are free in round 7.
 */
public final class RouteMarket extends AggregateRoot<RouteId> {

    private static final String INVALID = "operations.invalid_route_market";

    private final RouteId routeId;
    private final PlayerId playerId;
    private final HubId hubId;
    private final Iata from;
    private final Iata to;
    private final MarketTerms terms;
    private final Instant openedAtGame;
    private Fares fares;
    private Instant faresChangedAt;
    private MarketStatus status;
    private Instant closedAtGame;
    private final List<FarePeriod> history;

    private RouteMarket(RouteId routeId, PlayerId playerId, HubId hubId, Iata from, Iata to, MarketTerms terms,
                        Instant openedAtGame, Fares fares, Instant faresChangedAt, MarketStatus status,
                        Instant closedAtGame, List<FarePeriod> history) {
        this.routeId = Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        this.terms = Preconditions.requireNonNull(terms, INVALID, "terms are required");
        this.status = Preconditions.requireNonNull(status, INVALID, "status is required");
        Preconditions.require(status == MarketStatus.CLOSED || (from != null && to != null && openedAtGame != null
                && fares != null), INVALID, "An open market has airports, an opening time and fares");
        Preconditions.require((status == MarketStatus.CLOSED) == (closedAtGame != null), INVALID,
                "Exactly the closed markets have a closing time");
        this.hubId = hubId;
        this.from = from;
        this.to = to;
        this.openedAtGame = openedAtGame;
        this.fares = fares;
        this.faresChangedAt = faresChangedAt;
        this.closedAtGame = closedAtGame;
        this.history = new ArrayList<>(history == null ? List.of() : history);
        this.history.sort(Comparator.comparing(FarePeriod::effectiveFrom));
    }

    /** A route opened at game instant {@code gameNow}: fares at the reference fares from that game day. */
    public static RouteMarket open(RouteId routeId, PlayerId playerId, HubId hubId, Iata from, Iata to,
                                   MarketTerms terms, DemandModel demand, Instant gameNow) {
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        Fares reference = demand.referenceFares(terms.distanceKm());
        return new RouteMarket(routeId, playerId, hubId, from, to, terms, gameNow, reference, null, MarketStatus.OPEN,
                null, List.of(new FarePeriod(GameCalendar.dayOf(gameNow), reference)));
    }

    /** A route closed before it was seen opened. */
    public static RouteMarket tombstone(RouteId routeId, PlayerId playerId, Instant gameNow) {
        return new RouteMarket(routeId, playerId, null, null, null,
                new MarketTerms(0, MarketSize.DEFAULT, MarketSize.DEFAULT), null, null, null, MarketStatus.CLOSED,
                gameNow, List.of());
    }

    /** Rehydrates from persistence. Records no events. */
    public static RouteMarket restore(RouteId routeId, PlayerId playerId, HubId hubId, Iata from, Iata to,
                                      MarketTerms terms, Instant openedAtGame, Fares fares, Instant faresChangedAt,
                                      MarketStatus status, Instant closedAtGame, List<FarePeriod> history) {
        return new RouteMarket(routeId, playerId, hubId, from, to, terms, openedAtGame, fares, faresChangedAt, status,
                closedAtGame, history);
    }

    /**
     * Sets new fares at game instant {@code gameNow} (real time {@code now}); they apply from the next game day. The same fares
     * again change nothing.
     *
     * @return {@code true} if the fares changed ({@link FaresChanged} recorded)
     * @throws RouteClosedException                                                      the route is closed
     * @throws com.airlinemanager.operations.domain.exception.FareOutOfRangeException a fare outside its bounds
     * @throws FareChangeCooldownException                                               changed less than the cooldown ago
     */
    public boolean changeFares(Fares newFares, DemandModel demand, Duration cooldown, Instant gameNow, Instant now) {
        Preconditions.requireNonNull(newFares, Fares.INVALID, "Fares are required");
        Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        requireOpen();
        DemandModel.requireWithinBounds(newFares, referenceFares(demand));
        if (newFares.equals(fares)) {
            return false;
        }
        Instant changeableAt = faresChangeableAt(cooldown);
        if (gameNow.isBefore(changeableAt)) {
            throw new FareChangeCooldownException(routeId, changeableAt);
        }
        LocalDate effectiveFrom = GameCalendar.dayOf(gameNow).plusDays(1);
        history.removeIf(p -> p.effectiveFrom().equals(effectiveFrom));
        history.add(new FarePeriod(effectiveFrom, newFares));
        history.sort(Comparator.comparing(FarePeriod::effectiveFrom));
        fares = newFares;
        faresChangedAt = gameNow;
        registerEvent(new FaresChanged(UUID.randomUUID(), now, routeId, playerId, newFares, effectiveFrom));
        return true;
    }

    /** @return {@code true} if this closed the market; {@code false} if it was closed already */
    public boolean close(Instant gameNow) {
        if (status == MarketStatus.CLOSED) {
            return false;
        }
        status = MarketStatus.CLOSED;
        closedAtGame = Preconditions.requireNonNull(gameNow, INVALID, "gameNow is required");
        return true;
    }

    /** @throws RouteClosedException if the route is closed */
    public void requireOpen() {
        if (status != MarketStatus.OPEN) {
            throw new RouteClosedException(routeId);
        }
    }

    /** The fares valid at the start of {@code day}; the earliest ones for a day before the first; empty for a tombstone. */
    public Optional<Fares> faresOn(LocalDate day) {
        FarePeriod valid = null;
        for (FarePeriod p : history) {
            if (!p.effectiveFrom().isAfter(day)) {
                valid = p;
            }
        }
        if (valid == null && !history.isEmpty()) {
            valid = history.get(0);
        }
        return Optional.ofNullable(valid).map(FarePeriod::fares);
    }

    /** Game instant from which fares may change: the last change plus the cooldown, or the opening. */
    public Instant faresChangeableAt(Duration cooldown) {
        Preconditions.requireNonNull(cooldown, INVALID, "cooldown is required");
        if (faresChangedAt == null) {
            return openedAtGame == null ? Instant.EPOCH : openedAtGame;
        }
        return faresChangedAt.plus(cooldown);
    }

    public Fares referenceFares(DemandModel demand) {
        return demand.referenceFares(terms.distanceKm());
    }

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
    public Optional<HubId> hubId() { return Optional.ofNullable(hubId); }
    public Iata from() { return from; }
    public Iata to() { return to; }
    public MarketTerms terms() { return terms; }
    public Instant openedAtGame() { return openedAtGame; }
    public Fares fares() { return fares; }
    public Optional<Instant> faresChangedAt() { return Optional.ofNullable(faresChangedAt); }
    public MarketStatus status() { return status; }
    public Optional<Instant> closedAtGame() { return Optional.ofNullable(closedAtGame); }
    public List<FarePeriod> history() { return List.copyOf(history); }
}
