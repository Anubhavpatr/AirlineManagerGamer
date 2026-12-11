package com.airlinemanager.network.adapter.out.world;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Our reading of world-service's {@code GET /api/world/airports/{iata}} answer: only what a route needs. */
@JsonIgnoreProperties(ignoreUnknown = true)
record WorldAirportV1(String iata, Double latitude, Double longitude) {
}
