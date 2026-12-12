package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;
import com.airlinemanager.research.domain.model.StartOutcome;

/** {@code POST /api/research/{researchId}/start}: pay R$ (or nothing, when free) and run the research. */
public interface StartResearchUseCase {

    /**
     * @throws com.airlinemanager.research.domain.exception.ResearchNotFoundException     unknown id (404)
     * @throws com.airlinemanager.research.domain.exception.ResearchLockedException       prerequisites missing (409)
     * @throws com.airlinemanager.research.domain.exception.ResearchAlreadyDoneException  done (409)
     * @throws com.airlinemanager.research.domain.exception.ResearchBusyException         another one active (409)
     */
    StartOutcome start(PlayerId playerId, ResearchId researchId);
}
