package com.airlinemanager.banking.application.port.out;

import com.airlinemanager.banking.domain.model.CreditRating;
import com.airlinemanager.banking.domain.model.PlayerId;

import java.time.Instant;
import java.util.Optional;

/** {@link CreditRating} aggregates (row {@code credit_rating}, one per player). */
public interface CreditRatings {

    /**
     * The player's rating row under {@code PESSIMISTIC_WRITE}, created first if absent (insert-if-absent
     * {@code ON CONFLICT DO NOTHING} with the start score, then the row lock). Lock order (ADR 0042): after the
     * player's advisory lock when a market loan is taken; first when forecasts are judged, before their rows.
     */
    CreditRating lockOrCreate(PlayerId playerId, Instant now);

    /** Plain read; empty before the player's first market loan or judgement. */
    Optional<CreditRating> find(PlayerId playerId);

    /** Saves the score of a rating loaded by {@link #lockOrCreate} in this transaction. */
    void save(CreditRating rating);
}
