package com.airlinemanager.network.adapter.out.world;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Our reading of world-service's {@code GET /api/world/airports/{iata}} answer ({@code AirportResponse}):
 * the fields of ADR 0005 and 0012 plus the round 4 market fields of the frozen contract (ADR 0014):
 * {@code countryName}, {@code continent}, {@code annualPassengers}, {@code trafficStars}, {@code taxPerFlight}.
 * Boxed so a missing field is visible as {@code null}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record WorldAirportV1(String iata, String name, String city, String countryCode, String countryName,
                      String continent, Double latitude, Double longitude, Integer runwayCategory,
                      Long annualPassengers, Integer trafficStars, Long taxPerFlight) {
}
