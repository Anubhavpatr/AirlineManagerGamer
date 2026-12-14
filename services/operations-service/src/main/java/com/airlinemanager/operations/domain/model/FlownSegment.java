package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One assignment segment of the flown-aircraft replica (not an aggregate): an aircraft flying a route
 * with a cabin and a weekly calendar from game instant {@code fromGame} (inclusive) to {@code toGame}
 * (exclusive, {@code null} while open). Opened by {@code fleet.AircraftAssigned}, closed by
 * {@code fleet.AircraftUnassigned}; a schedule change closes one segment and opens the next, so each
 * departure is counted by exactly one segment. {@code roundTripMinutes} (round 9, V3) is the game minutes of
 * one rotation from {@code AircraftAssigned}, {@code null} when the event did not carry it (older rows).
 */
public record FlownSegment(UUID segmentId, AircraftId aircraftId, RouteId routeId, PlayerId playerId, Seats seats,
                           int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures,
                           Instant fromGame, Instant toGame, Integer roundTripMinutes) {

    public static final String INVALID = "operations.invalid_segment";

    public FlownSegment {
        Preconditions.requireNonNull(segmentId, INVALID, "segmentId is required");
        Preconditions.requireNonNull(aircraftId, INVALID, "aircraftId is required");
        Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.requireNonNull(seats, INVALID, "seats are required");
        Preconditions.require(cabinUnits >= 0, INVALID, "cabinUnits must not be negative");
        Preconditions.require(cruiseKmh > 0, INVALID, "cruiseKmh must be positive");
        Preconditions.require(distanceKm >= 0, INVALID, "distanceKm must not be negative");
        Preconditions.requireNonNull(departures, INVALID, "departures are required");
        Preconditions.requireNonNull(fromGame, INVALID, "fromGame is required");
        Preconditions.require(toGame == null || !toGame.isBefore(fromGame), INVALID, "toGame must not be before fromGame");
        Preconditions.require(roundTripMinutes == null || roundTripMinutes > 0, INVALID,
                "roundTripMinutes must be positive");
    }

    /** A segment without a round trip (rows and events from before round 9). */
    public FlownSegment(UUID segmentId, AircraftId aircraftId, RouteId routeId, PlayerId playerId, Seats seats,
                        int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures, Instant fromGame,
                        Instant toGame) {
        this(segmentId, aircraftId, routeId, playerId, seats, cabinUnits, cruiseKmh, distanceKm, departures, fromGame,
                toGame, null);
    }

    public static FlownSegment open(AircraftId aircraftId, RouteId routeId, PlayerId playerId, Seats seats,
                                    int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures,
                                    Instant fromGame) {
        return open(aircraftId, routeId, playerId, seats, cabinUnits, cruiseKmh, distanceKm, departures, fromGame, null);
    }

    public static FlownSegment open(AircraftId aircraftId, RouteId routeId, PlayerId playerId, Seats seats,
                                    int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures,
                                    Instant fromGame, Integer roundTripMinutes) {
        return new FlownSegment(UUID.randomUUID(), aircraftId, routeId, playerId, seats, cabinUnits, cruiseKmh,
                distanceKm, departures, fromGame, null, roundTripMinutes);
    }

    public boolean isOpen() {
        return toGame == null;
    }

    /** This segment ended at {@code gameTime} (never before it started). A closed segment stays as it is. */
    public FlownSegment closedAt(Instant gameTime) {
        Preconditions.requireNonNull(gameTime, INVALID, "gameTime is required");
        if (!isOpen()) {
            return this;
        }
        Instant end = gameTime.isBefore(fromGame) ? fromGame : gameTime;
        return new FlownSegment(segmentId, aircraftId, routeId, playerId, seats, cabinUnits, cruiseKmh, distanceKm,
                departures, fromGame, end, roundTripMinutes);
    }

    /** Departures flown on {@code day} while this segment was in force ({@code fromGame ≤ t < toGame}). */
    public int departuresOn(LocalDate day) {
        int count = 0;
        for (Instant t : departures.instantsOn(day)) {
            if (!t.isBefore(fromGame) && (toGame == null || t.isBefore(toGame))) {
                count++;
            }
        }
        return count;
    }
}
