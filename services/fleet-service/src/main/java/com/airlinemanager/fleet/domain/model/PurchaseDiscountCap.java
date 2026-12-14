package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.Instant;
import java.util.Optional;

/**
 * Fleet's replica of a player's purchase discount cap ({@code PURCHASE_DISCOUNT_CAP_BP} effects of
 * {@code research.ResearchCompleted}, ADR 0039). The largest value wins; a player with no row has the base
 * cap {@value PurchaseDiscount#BASE_CAP_BP} bp.
 *
 * @param completedAt when the research that set the cap completed; {@code null} for the base cap
 */
public record PurchaseDiscountCap(PlayerId playerId, int capBp, Instant completedAt) {

    public PurchaseDiscountCap {
        Preconditions.requireNonNull(playerId, PurchaseDiscount.INVALID, "playerId is required");
        Preconditions.require(isValidCap(capBp), PurchaseDiscount.INVALID, "The cap is 0 to 10,000 bp");
    }

    public static PurchaseDiscountCap base(PlayerId playerId) {
        return new PurchaseDiscountCap(playerId, PurchaseDiscount.BASE_CAP_BP, null);
    }

    /** Whether a research total can be a cap at all (the replica ignores anything else). */
    public static boolean isValidCap(long capBp) {
        return capBp > 0 && capBp <= PurchaseDiscount.FULL_BP;
    }

    /** The cap that applies to orders, never below the base. */
    public int effectiveBp() {
        return PurchaseDiscount.effectiveCap(capBp);
    }

    /** The cap raised to {@code newCapBp} if that is larger (largest wins), otherwise empty. */
    public Optional<PurchaseDiscountCap> raisedTo(int newCapBp, Instant at) {
        Preconditions.require(isValidCap(newCapBp), PurchaseDiscount.INVALID, "The cap is 1 to 10,000 bp");
        return newCapBp > capBp ? Optional.of(new PurchaseDiscountCap(playerId, newCapBp, at)) : Optional.empty();
    }
}
