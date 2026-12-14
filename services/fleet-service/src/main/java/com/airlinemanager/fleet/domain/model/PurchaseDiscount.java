package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;

/**
 * The multiple-purchase discount (round 11 brief F-a, ADR 0039). The source: the discount grows by a
 * fixed step per extra aircraft up to a cap that research raises, never the step. Our numbers: step
 * {@value #STEP_BP} basis points per extra aircraft, base cap {@value #BASE_CAP_BP} bp, 1 to
 * {@value #MAX_QUANTITY} aircraft of one model per order.
 */
public final class PurchaseDiscount {

    public static final String INVALID = "fleet.invalid_discount";
    public static final int STEP_BP = 150;
    public static final int BASE_CAP_BP = 600;
    public static final int MIN_QUANTITY = 1;
    public static final int MAX_QUANTITY = 10;
    /** 100 % in basis points: the largest cap the replica accepts. */
    public static final int FULL_BP = 10_000;

    private PurchaseDiscount() {
    }

    /** {@code min(capBp, 150 × (n − 1))}. */
    public static int discountBp(int quantity, int capBp) {
        requireQuantity(quantity);
        Preconditions.require(capBp >= 0 && capBp <= FULL_BP, INVALID, "The cap must be 0 to 10,000 bp");
        return Math.min(capBp, STEP_BP * (quantity - 1));
    }

    /** {@code price − floor(price × discountBp / 10,000)}: the discount is rounded down, the price up. */
    public static long unitPrice(long listPrice, int discountBp) {
        Preconditions.require(listPrice > 0, INVALID, "The list price must be positive");
        Preconditions.require(discountBp >= 0 && discountBp < FULL_BP, INVALID, "The discount must be 0 to 9,999 bp");
        return listPrice - Math.floorDiv(Math.multiplyExact(listPrice, (long) discountBp), FULL_BP);
    }

    /** The cap that applies: the replicated research total, never below the base cap. */
    public static int effectiveCap(int replicatedCapBp) {
        return Math.max(BASE_CAP_BP, replicatedCapBp);
    }

    /** @throws InvalidQuantityException outside {@value #MIN_QUANTITY}..{@value #MAX_QUANTITY} */
    public static int requireQuantity(Integer quantity) {
        if (quantity == null || quantity < MIN_QUANTITY || quantity > MAX_QUANTITY) {
            throw new InvalidQuantityException("An order is for " + MIN_QUANTITY + " to " + MAX_QUANTITY
                    + " aircraft of one model; got " + quantity);
        }
        return quantity;
    }
}
