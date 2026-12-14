package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.Characteristic;

import java.util.Map;

/** {@code GET /api/progression/characteristic-points}. {@code allocated} holds all five characteristics. */
public record CharacteristicPointsView(long unallocated, Map<Characteristic, Integer> allocated,
                                       int capPerCharacteristic, int step) {
}
