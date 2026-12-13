package com.airlinemanager.operations.application.port.in;

/** Keeps the player's research discounts on studies (round 8, ADR 0028). */
public interface ApplyStudyDiscountsUseCase {

    Outcome researchCompleted(StudyDiscountFact fact);

    enum Outcome { APPLIED, NO_CHANGE, DUPLICATE_EVENT }
}
