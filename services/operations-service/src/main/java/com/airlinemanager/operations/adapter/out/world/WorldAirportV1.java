package com.airlinemanager.operations.adapter.out.world;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Our reading of world-service's {@code GET /api/world/airports/{iata}} ({@code AirportResponse}):
 * position, {@code trafficStars} (ADR 0014) and the round 7 {@code marketSize} (ADR 0023; missing = 5).
 * Boxed so a missing field is visible as {@code null}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WorldAirportV1(String iata, Double latitude, Double longitude, Integer trafficStars, Integer marketSize) {
}
