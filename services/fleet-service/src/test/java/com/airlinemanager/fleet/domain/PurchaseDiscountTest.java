package com.airlinemanager.fleet.domain;

import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.OrderQuote;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscount;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 11 brief F-a: {@code discountBp(n, capBp) = min(capBp, 150 × (n − 1))}, the floor rounding, 1..10. */
class PurchaseDiscountTest {

    @ParameterizedTest(name = "n={0}, cap={1} -> {2} bp")
    @CsvSource({
            // n = 1 and 2 with every cap
            "1, 600, 0", "2, 600, 150", "1, 800, 0", "2, 800, 150", "1, 1000, 0", "2, 1000, 150", "1, 1200, 0",
            "2, 1200, 150",
            // base cap 600: the edge (n = 5 reaches it exactly) and above it
            "4, 600, 450", "5, 600, 600", "6, 600, 600", "10, 600, 600",
            // GEN-FLEET-1, 800: below the edge, capped above
            "6, 800, 750", "7, 800, 800", "10, 800, 800",
            // GEN-FLEET-2, 1,000
            "7, 1000, 900", "8, 1000, 1000", "10, 1000, 1000",
            // GEN-FLEET-3, 1,200: n = 9 reaches it exactly, n = 10 is capped
            "8, 1200, 1050", "9, 1200, 1200", "10, 1200, 1200"
    })
    void discountGrowsByTheStepUpToTheCap(int n, int cap, int expected) {
        assertThat(PurchaseDiscount.discountBp(n, cap)).isEqualTo(expected);
    }

    @Test
    void theUnitPriceRoundsTheDiscountDown() {
        // 1,234,567 × 150 / 10,000 = 18,518.5005 → 18,518 off
        assertThat(PurchaseDiscount.unitPrice(1_234_567, 150)).isEqualTo(1_216_049);
        // 999 × 150 / 10,000 = 14.985 → 14 off
        assertThat(PurchaseDiscount.unitPrice(999, 150)).isEqualTo(985);
        // a discount below one unit is nothing
        assertThat(PurchaseDiscount.unitPrice(66, 150)).isEqualTo(66);
        assertThat(PurchaseDiscount.unitPrice(1_200_000, 0)).isEqualTo(1_200_000);
        assertThat(PurchaseDiscount.unitPrice(1_200_000, 300)).isEqualTo(1_164_000);
    }

    @Test
    void theQuoteMultipliesTheRoundedUnitPrice() {
        AircraftModel odd = new AircraftModel(new AircraftModelId("KS-41"), "Odd", "Kestrel", 1600, 520,
                new RunwayCategory(3), 48, 8, 0, Money.cash(1_234_567), Money.cash(1), Money.cash(1));

        OrderQuote quote = OrderQuote.of(odd, 3, 600);

        assertThat(quote.discountBp()).isEqualTo(300);
        assertThat(quote.unitPrice()).isEqualTo(1_234_567 - 37_037); // floor(37,037.01)
        assertThat(quote.total()).isEqualTo(3 * (1_234_567 - 37_037));
        assertThat(quote.listPrice()).isEqualTo(1_234_567);
        assertThat(quote.capBp()).isEqualTo(600);
        assertThat(OrderQuote.of(Fixtures.SMALL, 3, 600)).isEqualTo(new OrderQuote(Fixtures.SMALL.id(), 3, 1_200_000,
                300, 1_164_000, 3_492_000, 600));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 10})
    void oneToTenAircraftPerOrder(int n) {
        assertThat(PurchaseDiscount.requireQuantity(n)).isEqualTo(n);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 11, 100})
    void otherQuantitiesAreRefused(int n) {
        assertThatThrownBy(() -> PurchaseDiscount.requireQuantity(n)).isInstanceOf(InvalidQuantityException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.invalid_quantity");
        assertThatThrownBy(() -> OrderQuote.of(Fixtures.SMALL, n, 600)).isInstanceOf(InvalidQuantityException.class);
    }

    @Test
    void aMissingQuantityIsRefused() {
        assertThatThrownBy(() -> PurchaseDiscount.requireQuantity(null)).isInstanceOf(InvalidQuantityException.class);
    }

    @Test
    void theCapReplicaKeepsTheLargestAndNeverGoesBelowTheBase() {
        PlayerId player = new PlayerId(UUID.randomUUID());
        Instant at = Instant.parse("2026-12-14T10:00:00Z");
        PurchaseDiscountCap base = PurchaseDiscountCap.base(player);
        assertThat(base.effectiveBp()).isEqualTo(600);

        PurchaseDiscountCap raised = base.raisedTo(1_000, at).orElseThrow();
        assertThat(raised.capBp()).isEqualTo(1_000);
        assertThat(raised.completedAt()).isEqualTo(at);
        assertThat(raised.raisedTo(800, at.plusSeconds(1))).isEmpty();
        assertThat(raised.raisedTo(1_000, at.plusSeconds(1))).isEmpty();
        assertThat(base.raisedTo(500, at)).isEmpty();
        assertThat(new PurchaseDiscountCap(player, 400, at).effectiveBp()).isEqualTo(600);
        assertThat(PurchaseDiscountCap.isValidCap(0)).isFalse();
        assertThat(PurchaseDiscountCap.isValidCap(10_001)).isFalse();
        assertThat(PurchaseDiscountCap.isValidCap(1_200)).isTrue();
    }
}
