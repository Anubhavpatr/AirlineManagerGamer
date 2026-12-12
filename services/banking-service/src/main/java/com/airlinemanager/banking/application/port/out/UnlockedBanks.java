package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.BankId;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.Instant;
import java.util.Set;

/** The {@code unlocked_bank} replica of the Research context's {@code BANK_UNLOCK} effects. */
public interface UnlockedBanks {

    /** The banks the player has unlocked by research (the starter bank needs no row). */
    Set<BankId> findByPlayer(PlayerId playerId);

    /**
     * Idempotent insert ({@code INSERT … ON CONFLICT DO NOTHING}, PK {@code (player_id, bank_id)}).
     *
     * @return {@code true} if the row is new
     */
    boolean unlock(PlayerId playerId, BankId bankId, String researchId, Instant unlockedAt);
}
