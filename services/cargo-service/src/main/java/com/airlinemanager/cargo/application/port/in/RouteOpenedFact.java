package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;

import java.time.Instant;
import java.util.UUID;

/** {@code network.RouteOpened} v1. */
public record RouteOpenedFact(UUID eventId, Instant occurredAt, RouteId routeId, PlayerId playerId, Iata from, Iata to,
                              CargoTerms terms) {
}
