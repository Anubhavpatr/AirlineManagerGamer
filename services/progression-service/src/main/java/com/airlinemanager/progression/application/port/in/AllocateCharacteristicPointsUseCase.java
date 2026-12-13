package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

/** Moves points from the pool to one passenger characteristic (final). */
public interface AllocateCharacteristicPointsUseCase {

    /**
     * @param characteristic as sent by the client (validated: {@code progression.invalid_characteristic})
     */
    void allocate(PlayerId playerId, String characteristic, int points);
}
