package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.CargoServices;
import com.airlinemanager.cargo.domain.model.PlayerId;

import java.util.Optional;

/** The players' cargo services. A player without a row has every service at 0. */
public interface CargoServicesRepository {

    Optional<CargoServices> find(PlayerId playerId);

    /**
     * Locks the player's row ({@code PESSIMISTIC_WRITE}), creating it under the advisory xact lock
     * {@code cargo.services:<playerId>} when it does not exist yet.
     */
    CargoServices findOrCreateForUpdate(PlayerId playerId);

    /** Saves changed services; the history only ever grows. */
    void save(CargoServices services);
}
