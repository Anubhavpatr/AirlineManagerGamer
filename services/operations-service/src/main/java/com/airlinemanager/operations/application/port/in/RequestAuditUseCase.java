package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.PlayerId;

/** A paid audit of an airport pair (looks both airports up in the World context first). */
public interface RequestAuditUseCase {

    StudyView requestAudit(PlayerId playerId, Iata from, Iata to);
}
