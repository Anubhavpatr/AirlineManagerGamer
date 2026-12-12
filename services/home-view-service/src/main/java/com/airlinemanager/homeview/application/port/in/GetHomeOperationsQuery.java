package com.airlinemanager.homeview.application.port.in;

import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.PlayerId;

import java.util.Optional;

public interface GetHomeOperationsQuery {

    /** The player's latest daily result; empty until the first one is projected. */
    Optional<HomeOperations> getOperations(PlayerId playerId);
}
