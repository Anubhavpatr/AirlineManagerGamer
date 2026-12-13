package com.airlinemanager.progression.application.port.in;

/** Adds a completed research's characteristic points to the unallocated pool, once per research. */
public interface GrantCharacteristicPointsUseCase {

    enum Outcome { GRANTED, NO_POINTS, DUPLICATE_RESEARCH, DUPLICATE_EVENT }

    Outcome researchCompleted(ResearchGrantFact fact);
}
