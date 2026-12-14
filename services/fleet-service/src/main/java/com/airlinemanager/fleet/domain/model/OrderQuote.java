package com.airlinemanager.fleet.domain.model;

import com.airlinemanager.domaincore.Preconditions;

/**
 * The price of {@code quantity} aircraft of one model under the player's cap (ADR 0039):
 * {@code unitPrice = listPrice − floor(listPrice × discountBp / 10,000)}, {@code total = quantity × unitPrice}.
 */
public record OrderQuote(AircraftModelId modelId, int quantity, long listPrice, int discountBp, long unitPrice,
                         long total, int capBp) {

    public OrderQuote {
        Preconditions.requireNonNull(modelId, PurchaseDiscount.INVALID, "modelId is required");
        Preconditions.require(total == Math.multiplyExact(quantity, unitPrice), PurchaseDiscount.INVALID,
                "total = quantity × unitPrice");
    }

    /**
     * @param capBp the player's effective cap ({@link PurchaseDiscount#effectiveCap})
     * @throws com.airlinemanager.fleet.domain.exception.InvalidQuantityException outside 1..10
     */
    public static OrderQuote of(AircraftModel model, int quantity, int capBp) {
        Preconditions.requireNonNull(model, PurchaseDiscount.INVALID, "model is required");
        int discountBp = PurchaseDiscount.discountBp(quantity, capBp);
        long listPrice = model.price().amount();
        long unitPrice = PurchaseDiscount.unitPrice(listPrice, discountBp);
        return new OrderQuote(model.id(), quantity, listPrice, discountBp, unitPrice,
                Math.multiplyExact(quantity, unitPrice), capBp);
    }
}
