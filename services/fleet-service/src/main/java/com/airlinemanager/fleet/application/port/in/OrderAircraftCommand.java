package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.util.Objects;

/** A player orders an aircraft of {@code modelId} with {@code cabin}. The player id comes from the token. */
public record OrderAircraftCommand(PlayerId playerId, AircraftModelId modelId, CabinLayout cabin) {

    public OrderAircraftCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(cabin, "cabin");
    }
}
