package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

/** {@code GET /api/operations/characteristics} (round 9 brief, B5). */
public interface GetCharacteristicsQuery {

    CharacteristicsView characteristics(PlayerId playerId);
}
