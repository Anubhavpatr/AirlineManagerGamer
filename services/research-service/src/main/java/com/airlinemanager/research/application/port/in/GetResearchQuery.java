package com.airlinemanager.research.application.port.in;

import com.airlinemanager.research.domain.model.PlayerId;
import com.airlinemanager.research.domain.model.ResearchId;

/** Read side of the tree. A player without a profile yet sees a fresh one (nothing is written). */
public interface GetResearchQuery {

    ResearchOverview overview(PlayerId playerId);

    /** @throws com.airlinemanager.research.domain.exception.ResearchNotFoundException unknown id */
    ItemView item(PlayerId playerId, ResearchId researchId);
}
