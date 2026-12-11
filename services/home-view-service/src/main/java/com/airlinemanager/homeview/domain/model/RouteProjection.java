package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * What the Home screen knows about one route of the Network context (CQRS projection, not an
 * aggregate). A route is unknown, open (shown on the globe) or closed.
 *
 * <p>Rules (ADR 0009): an event that occurred before the last applied one is stale and ignored
 * (ADR 0004 decision 1). Closing is final for a route id: once closed, every later
 * {@code RouteOpened} is ignored, also one that arrives after its {@code RouteClosed} (the closed
 * route is kept as a tombstone). A close of an unknown route is recorded for that reason.
 */
public final class RouteProjection {

    public enum State { UNKNOWN, OPEN, CLOSED }

    private static final String INVALID = "home.invalid_route_projection";

    private final RouteId routeId;
    private State state;
    private PlayerId playerId;
    private HomeRoute route;
    private Instant eventAt;

    private RouteProjection(RouteId routeId, State state, PlayerId playerId, HomeRoute route, Instant eventAt) {
        this.routeId = Preconditions.requireNonNull(routeId, INVALID, "Route id is required");
        this.state = state;
        this.playerId = playerId;
        this.route = route;
        this.eventAt = eventAt;
    }

    /** A route nothing has been projected for yet. */
    public static RouteProjection unknown(RouteId routeId) {
        return new RouteProjection(routeId, State.UNKNOWN, null, null, null);
    }

    public static RouteProjection restoreOpen(HomeRoute route, Instant eventAt) {
        Preconditions.requireNonNull(route, INVALID, "Route is required");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
        return new RouteProjection(route.id(), State.OPEN, route.playerId(), route, eventAt);
    }

    public static RouteProjection restoreClosed(RouteId routeId, PlayerId playerId, Instant eventAt) {
        Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
        return new RouteProjection(routeId, State.CLOSED, playerId, null, eventAt);
    }

    /** From {@code network.RouteOpened}: shows or replaces the route. @return false if ignored */
    public boolean routeOpened(HomeRoute opened, Instant occurredAt) {
        Preconditions.requireNonNull(opened, INVALID, "Route is required");
        Preconditions.require(opened.id().equals(routeId), INVALID, "Route id does not match");
        if (state == State.CLOSED || isStale(occurredAt)) {
            return false;
        }
        state = State.OPEN;
        playerId = opened.playerId();
        route = opened;
        eventAt = occurredAt;
        return true;
    }

    /**
     * From {@code network.RouteClosed}: removes the route and keeps a tombstone. The player of an
     * open route is kept as projected. @return false if ignored (stale, or already closed)
     */
    public boolean routeClosed(PlayerId closedBy, Instant occurredAt) {
        Preconditions.requireNonNull(closedBy, INVALID, "Player id is required");
        if (state == State.CLOSED || isStale(occurredAt)) {
            return false;
        }
        if (playerId == null) {
            playerId = closedBy;
        }
        state = State.CLOSED;
        route = null;
        eventAt = occurredAt;
        return true;
    }

    private boolean isStale(Instant occurredAt) {
        Preconditions.requireNonNull(occurredAt, "home.invalid_event", "occurredAt is required");
        return eventAt != null && occurredAt.isBefore(eventAt);
    }

    public RouteId routeId() { return routeId; }
    public State state() { return state; }
    public Optional<PlayerId> playerId() { return Optional.ofNullable(playerId); }
    /** The route as the globe shows it; empty unless {@link State#OPEN}. */
    public Optional<HomeRoute> route() { return Optional.ofNullable(route); }
    public Optional<Instant> eventAt() { return Optional.ofNullable(eventAt); }
}
