package com.airlinemanager.fleet.adapter.out.world;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Our reading of world-service's {@code GET /api/world/airports/{iata}} answer: only what the fit rule
 * needs. {@code runwayCategory} (1..10) is an additive field of World's contract (ADR 0011).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WorldAirportV1(String iata, Integer runwayCategory) {
}
