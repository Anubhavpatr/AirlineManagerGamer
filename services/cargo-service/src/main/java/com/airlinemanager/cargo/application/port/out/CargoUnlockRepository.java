package com.airlinemanager.cargo.application.port.out;

import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.CargoUnlocks;
import com.airlinemanager.cargo.domain.model.PlayerId;

/** What research has opened for each player. Rows are only ever added. */
public interface CargoUnlockRepository {

    /** @return {@code false} if the player already has this unlock */
    boolean insertIfAbsent(CargoUnlock unlock);

    CargoUnlocks findByPlayer(PlayerId playerId);
}
