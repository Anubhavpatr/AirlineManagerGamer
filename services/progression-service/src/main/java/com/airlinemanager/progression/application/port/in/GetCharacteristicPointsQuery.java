package com.airlinemanager.progression.application.port.in;

import com.airlinemanager.progression.domain.model.PlayerId;

public interface GetCharacteristicPointsQuery {

    CharacteristicPointsView characteristicPoints(PlayerId playerId);
}
