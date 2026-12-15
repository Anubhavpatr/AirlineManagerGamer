package com.airlinemanager.staff.application.port.in;

import com.airlinemanager.staff.domain.model.PlayerId;

/**
 * The second mini transaction of a research perk (round 13, U-e): recompute the player's workforce with the stored
 * perks. Idempotent: call it after every {@link RecordResearchPerksUseCase}, a duplicate too.
 */
public interface ApplyResearchPerksUseCase {

    enum Outcome { PAYROLL_CHANGED, NO_CHANGE, NO_WORKFORCE }

    Outcome recompute(PlayerId playerId);
}
