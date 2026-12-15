package com.airlinemanager.staff.application.port.in;

/** The first mini transaction of a research perk (round 13, U-e): store the player's totals. */
public interface RecordResearchPerksUseCase {

    enum Outcome { APPLIED, NO_CHANGE, DUPLICATE_EVENT }

    Outcome researchCompleted(ResearchPerksFact fact);
}
