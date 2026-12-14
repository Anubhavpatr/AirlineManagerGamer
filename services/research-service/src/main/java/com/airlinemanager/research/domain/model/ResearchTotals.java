package com.airlinemanager.research.domain.model;

/**
 * What a player's DONE researches add up to. Discounts, the Lab level and the purchase discount cap are the
 * largest value among the DONE items of their kind (each level states the total); characteristic points are
 * summed. {@code purchaseDiscountCapBp} 0 = no fleet purchasing research done (fleet's base cap applies).
 */
public record ResearchTotals(int labLevel, int auditDiscountPercent, int simulationDiscountPercent,
                             boolean cargoUnlocked, long characteristicPoints, int purchaseDiscountCapBp) {

    public static final ResearchTotals NONE = new ResearchTotals(0, 0, 0, false, 0, 0);

    /** The round 8 to 10 totals (no purchase discount cap). */
    public ResearchTotals(int labLevel, int auditDiscountPercent, int simulationDiscountPercent,
                          boolean cargoUnlocked, long characteristicPoints) {
        this(labLevel, auditDiscountPercent, simulationDiscountPercent, cargoUnlocked, characteristicPoints, 0);
    }
}
