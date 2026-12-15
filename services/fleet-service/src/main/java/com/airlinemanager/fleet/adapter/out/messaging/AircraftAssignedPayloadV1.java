package com.airlinemanager.fleet.adapter.out.messaging;

import java.util.List;

/**
 * Payload of {@code fleet.AircraftAssigned} v1. {@code departures} (sorted minutes of the week) is
 * additive in round 6 (ADR 0021), still v1: {@code weeklyRotations} is their count. Additive in
 * round 7 (ADR 0023), still v1: the cabin's seats {@code economy}, {@code business}, {@code first}
 * (cabin units = economy + 2 × business + 3 × first), the model's {@code cruiseKmh}, the
 * {@code roundTripMinutes} of one rotation (game minutes, ground time included) and the route's
 * {@code distanceKm}. Boxed so a reader of an older event sees {@code null}; this producer always
 * sends all of them. Additive in round 13 (ADR 0045), still v1: {@code cargoTonnes}, above 0 for a freighter (whose
 * seats are all 0), 0 for a passenger aircraft.
 */
public record AircraftAssignedPayloadV1(String aircraftId, String playerId, String routeId, int weeklyRotations,
                                        List<Integer> departures, Integer economy, Integer business, Integer first,
                                        Integer cruiseKmh, Long roundTripMinutes, Long distanceKm,
                                        Integer cargoTonnes) {
}
