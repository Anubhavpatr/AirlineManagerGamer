package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WeeklyDepartures;

import java.time.Instant;
import java.util.UUID;

/** {@code fleet.AircraftAssigned} v1 of a freighter ({@code cargoTonnes} > 0). */
public record FreighterAssignedFact(UUID eventId, Instant occurredAt, AircraftId aircraftId, PlayerId playerId,
                                    RouteId routeId, int cargoTonnes, WeeklyDepartures departures,
                                    Integer roundTripMinutes) {
}
