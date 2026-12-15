package com.airlinemanager.staff.application.service;

import com.airlinemanager.staff.application.port.out.ResearchPerkRepository;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.Wages;

/**
 * A player's effective wages and training costs: the configured ones with the player's research perks (round 13 brief
 * U-e). A plain read of {@code research_perk} in the caller's transaction. A use case that changes the workforce calls
 * it <em>after</em> locking the workforce row, so it sees every perk the recomputation has already been applied with.
 */
public class PlayerTerms {

    private final Wages wages;
    private final TrainingCosts costs;
    private final ResearchPerkRepository perks;

    public PlayerTerms(Wages wages, TrainingCosts costs, ResearchPerkRepository perks) {
        this.wages = wages;
        this.costs = costs;
        this.perks = perks;
    }

    /** The perks and the values they give. */
    public record Terms(ResearchPerks perks, Wages wages, TrainingCosts trainingCosts) {
    }

    public Terms of(PlayerId playerId) {
        ResearchPerks p = perks.perksOf(playerId);
        return new Terms(p, p.applyTo(wages), p.applyTo(costs));
    }
}
