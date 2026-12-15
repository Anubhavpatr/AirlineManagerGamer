package com.airlinemanager.cargo.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One assignment segment of the freighter replica (not an aggregate), as operations' flown aircraft: a freighter
 * flying a route with a weekly calendar from game instant {@code fromGame} (inclusive) to {@code toGame} (exclusive,
 * {@code null} while open). Opened by {@code fleet.AircraftAssigned}, closed by {@code fleet.AircraftUnassigned}.
 *
 * @param roundTripMinutes game minutes of one rotation, {@code null} when the event did not carry it
 */
public record FreighterSegment(UUID segmentId, AircraftId aircraftId, RouteId routeId, PlayerId playerId,
                               int cargoTonnes, WeeklyDepartures departures, Integer roundTripMinutes,
                               Instant fromGame, Instant toGame) {

    public static final String INVALID = "cargo.invalid_segment";

    public FreighterSegment {
        Preconditions.requireNonNull(segmentId, INVALID, "segmentId is required");
        Preconditions.requireNonNull(aircraftId, INVALID, "aircraftId is required");
        Preconditions.requireNonNull(routeId, INVALID, "routeId is required");
        Preconditions.requireNonNull(playerId, INVALID, "playerId is required");
        Preconditions.require(cargoTonnes > 0, INVALID, "A freighter carries at least one tonne");
        Preconditions.requireNonNull(departures, INVALID, "departures are required");
        Preconditions.require(roundTripMinutes == null || roundTripMinutes > 0, INVALID,
                "roundTripMinutes must be positive");
        Preconditions.requireNonNull(fromGame, INVALID, "fromGame is required");
        Preconditions.require(toGame == null || !toGame.isBefore(fromGame), INVALID,
                "toGame must not be before fromGame");
    }

    public static FreighterSegment open(AircraftId aircraftId, RouteId routeId, PlayerId playerId, int cargoTonnes,
                                        WeeklyDepartures departures, Integer roundTripMinutes, Instant fromGame) {
        return new FreighterSegment(UUID.randomUUID(), aircraftId, routeId, playerId, cargoTonnes, departures,
                roundTripMinutes, fromGame, null);
    }

    public boolean isOpen() {
        return toGame == null;
    }

    /** This segment ended at {@code gameTime} (never before it started). A closed segment stays as it is. */
    public FreighterSegment closedAt(Instant gameTime) {
        Preconditions.requireNonNull(gameTime, INVALID, "gameTime is required");
        if (!isOpen()) {
            return this;
        }
        return new FreighterSegment(segmentId, aircraftId, routeId, playerId, cargoTonnes, departures,
                roundTripMinutes, fromGame, gameTime.isBefore(fromGame) ? fromGame : gameTime);
    }

    /** Departures flown on {@code day} while this segment was in force ({@code fromGame ≤ t < toGame}). */
    public int departuresOn(LocalDate day) {
        return (int) departures.instantsOn(day).stream()
                .filter(t -> !t.isBefore(fromGame) && (toGame == null || t.isBefore(toGame)))
                .count();
    }

    /** Tonnes per direction this calendar offers on {@code day}'s weekday, whenever the segment started. */
    public long weekdayCapacity(LocalDate day) {
        return (long) cargoTonnes * departures.countOnWeekday(GameCalendar.weekdayIndex(day));
    }
}
