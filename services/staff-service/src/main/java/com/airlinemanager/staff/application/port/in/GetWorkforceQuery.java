package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.TrainingRequest;

import java.util.UUID;

/** Reads a player's staff, hiring and (round 12) training requests (plain reads). */
public interface GetWorkforceQuery {

    WorkforceView workforce(PlayerId playerId);

    /** @throws com.airlinemanager.staff.domain.exception.HiringNotFoundException {@code staff.hiring_not_found} */
    HiringRequest hiring(PlayerId playerId, UUID requestId);

    /** @throws com.airlinemanager.staff.domain.exception.TrainingNotFoundException {@code staff.training_not_found} */
    TrainingRequest training(PlayerId playerId, UUID requestId);
}
