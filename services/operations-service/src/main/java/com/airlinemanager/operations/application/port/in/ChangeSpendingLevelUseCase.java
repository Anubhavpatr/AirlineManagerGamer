package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.SpendingChange;

/** {@code PUT /api/operations/spending} (round 9 brief, B3). */
public interface ChangeSpendingLevelUseCase {

    /**
     * @throws com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException     not −500..500
     * @throws com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException within a game day of
     *                                                                                        the last change
     */
    SpendingChange changeSpendingLevel(PlayerId playerId, int level);
}
