package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;

import java.time.Instant;
import java.util.UUID;

/**
 * {@code fleet.AircraftAssigned} v1 as this context reads it. {@code supply} is null when the event
 * lacks the round 7 fields (cabin, speed or distance) or the calendar: no segment is opened then.
 */
public record AircraftAssignedFact(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                                   RouteId routeId, Supply supply) {

    /**
     * What an assignment offers until it ends. {@code roundTripMinutes} (round 9, V3) is {@code null} when the
     * event did not carry it.
     */
    public record Supply(Seats seats, int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures,
                         Integer roundTripMinutes) {

        public Supply(Seats seats, int cabinUnits, int cruiseKmh, long distanceKm, WeeklyDepartures departures) {
            this(seats, cabinUnits, cruiseKmh, distanceKm, departures, null);
        }
    }
}
