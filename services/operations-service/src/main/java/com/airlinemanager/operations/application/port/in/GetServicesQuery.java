package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;

/** {@code GET /api/operations/services} (round 11 brief S-d). Reads only. */
public interface GetServicesQuery {

    ServicesView services(PlayerId playerId);
}
