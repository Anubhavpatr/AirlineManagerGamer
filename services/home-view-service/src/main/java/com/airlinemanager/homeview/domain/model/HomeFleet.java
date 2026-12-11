package com.airlinemanager.homeview.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * What the Home screen's Fleet button shows for one player: how many aircraft they have and how
 * many of those are not assigned to a route (CQRS projection of {@code fleet.aircraft.events.v1},
 * not an aggregate). ADR 0012.
 *
 * <p>The counters change by deltas, so each event must be applied once (the caller's inbox) and
 * an event that occurred before the last applied one is ignored as stale, like every other Home
 * projection (ADR 0004 decision 1; equal times apply). A delta that would break
 * {@code 0 <= unassigned <= aircraft} is clamped instead of rejected: the projection never shows a
 * negative count, and the caller logs a warning.
 */
public final class HomeFleet {

    /** What applying one event did. */
    public enum Change {
        APPLIED,
        /** Applied, but a counter was clamped to keep {@code 0 <= unassigned <= aircraft}. */
        CLAMPED
    }

    private static final String INVALID = "home.invalid_fleet";

    private final PlayerId playerId;
    private int aircraftCount;
    private int unassignedCount;
    private Instant eventAt;

    private HomeFleet(PlayerId playerId, int aircraftCount, int unassignedCount, Instant eventAt) {
        this.playerId = Preconditions.requireNonNull(playerId, INVALID, "Player id is required");
        Preconditions.require(aircraftCount >= 0, INVALID, "aircraftCount must not be negative");
        Preconditions.require(unassignedCount >= 0 && unassignedCount <= aircraftCount, INVALID,
                "unassignedCount must be between 0 and aircraftCount");
        this.aircraftCount = aircraftCount;
        this.unassignedCount = unassignedCount;
        this.eventAt = eventAt;
    }

    /** A player no fleet event has been projected for yet. */
    public static HomeFleet empty(PlayerId playerId) {
        return new HomeFleet(playerId, 0, 0, null);
    }

    public static HomeFleet restore(PlayerId playerId, int aircraftCount, int unassignedCount, Instant eventAt) {
        Preconditions.requireNonNull(eventAt, INVALID, "eventAt is required");
        return new HomeFleet(playerId, aircraftCount, unassignedCount, eventAt);
    }

    /** From {@code fleet.AircraftDelivered}: a new aircraft, not yet on a route. */
    public Change aircraftDelivered(Instant occurredAt) {
        return apply(occurredAt, 1, 1);
    }

    /** From {@code fleet.AircraftAssigned}: one unassigned aircraft fewer. */
    public Change aircraftAssigned(Instant occurredAt) {
        return apply(occurredAt, 0, -1);
    }

    /** From {@code fleet.AircraftUnassigned}: one unassigned aircraft more. */
    public Change aircraftUnassigned(Instant occurredAt) {
        return apply(occurredAt, 0, 1);
    }

    private Change apply(Instant occurredAt, int aircraftDelta, int unassignedDelta) {
        Preconditions.requireNonNull(occurredAt, "home.invalid_event", "occurredAt is required");
        // No "older event is stale" check: these are counters over all of a player's aircraft, and
        // events of different aircraft can reach the topic out of occurredAt order (two transactions
        // committing in the other order). Every delta must count once; the inbox (eventId) already
        // drops redeliveries, and one aircraft's events arrive in order (same key, outbox order).
        int aircraft = aircraftCount + aircraftDelta;
        int unassigned = unassignedCount + unassignedDelta;
        boolean clamped = false;
        if (aircraft < 0) {
            aircraft = 0;
            clamped = true;
        }
        if (unassigned < 0) {
            unassigned = 0;
            clamped = true;
        }
        if (unassigned > aircraft) {
            unassigned = aircraft;
            clamped = true;
        }
        aircraftCount = aircraft;
        unassignedCount = unassigned;
        if (eventAt == null || occurredAt.isAfter(eventAt)) {
            eventAt = occurredAt;
        }
        return clamped ? Change.CLAMPED : Change.APPLIED;
    }

    public PlayerId playerId() { return playerId; }
    public int aircraftCount() { return aircraftCount; }
    public int unassignedCount() { return unassignedCount; }
    /** The {@code occurredAt} of the last applied event; empty until the first one. */
    public Optional<Instant> eventAt() { return Optional.ofNullable(eventAt); }
}
