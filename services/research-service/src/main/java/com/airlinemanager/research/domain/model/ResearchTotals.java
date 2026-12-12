package com.airlinemanager.research.domain.model;

/**
 * What a player's DONE researches add up to. Discounts and the Lab level are the largest value among
 * the DONE items of their kind (each level states the total); characteristic points are summed.
 */
public record ResearchTotals(int labLevel, int auditDiscountPercent, int simulationDiscountPercent,
                             boolean cargoUnlocked, long characteristicPoints) {

    public static final ResearchTotals NONE = new ResearchTotals(0, 0, 0, false, 0);
}
