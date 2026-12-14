package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.CharacteristicPointsView;
import com.airlinemanager.progression.application.port.in.GetCharacteristicPointsQuery;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.domain.model.CharacteristicPoints;
import com.airlinemanager.progression.domain.model.PlayerId;
import org.springframework.transaction.annotation.Transactional;

public class GetCharacteristicPointsService implements GetCharacteristicPointsQuery {

    private final CharacteristicPointsRepository points;

    public GetCharacteristicPointsService(CharacteristicPointsRepository points) {
        this.points = points;
    }

    @Override
    @Transactional(readOnly = true)
    public CharacteristicPointsView characteristicPoints(PlayerId playerId) {
        CharacteristicPoints pool = points.find(playerId).orElseGet(() -> CharacteristicPoints.empty(playerId));
        return new CharacteristicPointsView(pool.unallocated(), pool.allocated(), CharacteristicPoints.CAP,
                CharacteristicPoints.STEP);
    }
}
