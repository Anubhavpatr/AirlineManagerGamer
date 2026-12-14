package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;

import java.util.UUID;

/** Reads a player's staff and hiring requests (plain reads). */
public interface GetWorkforceQuery {

    WorkforceView workforce(PlayerId playerId);

    /** @throws com.airlinemanager.staff.domain.exception.HiringNotFoundException {@code staff.hiring_not_found} */
    HiringRequest hiring(PlayerId playerId, UUID requestId);
}
