package com.airlinemanager.operations.application.port.in;

import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.StudyId;

/** One of the player's studies. */
public interface GetStudyQuery {

    /** @throws com.airlinemanager.operations.domain.exception.StudyNotFoundException unknown or another player's */
    StudyView getStudy(PlayerId playerId, StudyId studyId);
}
