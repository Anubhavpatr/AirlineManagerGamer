package com.airlinemanager.fleet.application.port.in;

import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.PlayerId;

import java.util.Objects;

/** {@code POST /api/fleet/orders}. {@code quantity} may be {@code null} (missing): {@code fleet.invalid_quantity}. */
public record PlaceAircraftOrderCommand(PlayerId playerId, AircraftModelId modelId, CabinLayout cabin,
                                        Integer quantity) {

    public PlaceAircraftOrderCommand {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(cabin, "cabin");
    }
}
