package com.airlinemanager.fleet.domain.event;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.RouteId;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The aircraft now flies {@code weeklyRotations} round trips a week on the route, departing at
 * {@code departures} (sorted minutes of the week, ADR 0021; {@code weeklyRotations} is their count).
 * Since round 7 (ADR 0023) it also carries what Operations needs to fly it: the {@code cabin} (it
 * cannot change while assigned), the model's {@code cruiseKmh}, the {@code roundTripMinutes} of one
 * rotation and the route's {@code distanceKm}. Round 13 (ADR 0045): {@code cargoTonnes}, 0 for a passenger aircraft;
 * a freighter's cabin has no seats.
 */
public record AircraftAssigned(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                               RouteId routeId, int weeklyRotations, List<Integer> departures, CabinLayout cabin,
                               int cruiseKmh, long roundTripMinutes, long distanceKm, int cargoTonnes)
        implements DomainEvent {

    public AircraftAssigned {
        departures = List.copyOf(departures);
        Objects.requireNonNull(cabin, "cabin");
    }

    /** A passenger aircraft's assignment. */
    public AircraftAssigned(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                            RouteId routeId, int weeklyRotations, List<Integer> departures, CabinLayout cabin,
                            int cruiseKmh, long roundTripMinutes, long distanceKm) {
        this(eventId, occurredAt, aircraftId, playerId, routeId, weeklyRotations, departures, cabin, cruiseKmh,
                roundTripMinutes, distanceKm, 0);
    }
}
