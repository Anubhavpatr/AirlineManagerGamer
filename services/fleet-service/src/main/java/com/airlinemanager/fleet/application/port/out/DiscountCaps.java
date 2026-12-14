package com.airlinemanager.fleet.application.port.out;

import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;

/**
 * Fleet's replica of the players' purchase discount caps ({@code purchase_discount_cap}, round 11, ADR 0039).
 */
public interface DiscountCaps {

    /**
     * The player's cap as stored, or the base cap when there is no row. Plain read without a lock: a cap
     * only ever grows, so a read that misses a raise committed a moment later only quotes the older cap.
     */
    PurchaseDiscountCap find(PlayerId playerId);

    /**
     * The player's row, inserted with the base cap if absent ({@code INSERT … ON CONFLICT DO NOTHING}), then
     * locked with {@code PESSIMISTIC_WRITE} until the transaction ends.
     */
    PurchaseDiscountCap lockOrCreate(PlayerId playerId);

    /** Writes a row obtained from {@link #lockOrCreate} in this transaction. */
    void save(PurchaseDiscountCap cap);
}
