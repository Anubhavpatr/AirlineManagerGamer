package com.airlinemanager.network.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.DemandEstimator;
import com.airlinemanager.network.domain.model.DiscountCurve;
import com.airlinemanager.network.domain.model.HubPricing;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.RoutePricing;
import com.airlinemanager.network.domain.model.RouteQuote;
import com.airlinemanager.network.domain.model.WeeklyDemand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.stream.LongStream;

import static com.airlinemanager.network.domain.Fixtures.AUDIT_PRICING;
import static com.airlinemanager.network.domain.Fixtures.DEMAND;
import static com.airlinemanager.network.domain.Fixtures.DISCOUNT;
import static com.airlinemanager.network.domain.Fixtures.DXB_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.HUB_PRICING;
import static com.airlinemanager.network.domain.Fixtures.JFK_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.PRICING;
import static com.airlinemanager.network.domain.Fixtures.ROUTE_PRICING;
import static com.airlinemanager.network.domain.Fixtures.SHJ_PROFILE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The pure pricing functions of ADR 0015 at their boundaries, with the default numbers. */
class PricingRulesTest {

    static final Iata A = new Iata("AAA");
    static final Iata B = new Iata("BBB");

    // --- hub price ---------------------------------------------------------------------------------

    @Test
    void theFirstHubIsFree() {
        assertThat(HUB_PRICING.isFree(0)).isTrue();
        assertThat(HUB_PRICING.priceFor(87_000_000, 0)).isEqualTo(Money.cash(0));
    }

    @Test
    void aSecondHubCostsTheAirportPriceTimesOneAndAHalf() {
        assertThat(HUB_PRICING.isFree(1)).isFalse();
        // (100,000 + 0.01 × 87,000,000) × (1 + 0.5 × 1)
        assertThat(HUB_PRICING.priceFor(87_000_000, 1)).isEqualTo(Money.cash(1_455_000));
    }

    @Test
    void aThirdHubCostsTheAirportPriceTimesTwo() {
        assertThat(HUB_PRICING.priceFor(87_000_000, 2)).isEqualTo(Money.cash(1_940_000));
    }

    @Test
    void busierAirportsCostMore() {
        assertThat(HUB_PRICING.priceFor(15_000_000, 1).amount()).isLessThan(HUB_PRICING.priceFor(87_000_000, 1).amount());
        assertThat(HUB_PRICING.priceFor(0, 1)).isEqualTo(Money.cash(150_000));
    }

    @Test
    void hubPriceRoundsHalfUp() {
        // (100,000 + 1) × 1.5 = 150,001.5
        assertThat(HUB_PRICING.priceFor(100, 1)).isEqualTo(Money.cash(150_002));
        // (100,000 + 0.5) × 1.5 = 150,000.75
        assertThat(HUB_PRICING.priceFor(50, 1)).isEqualTo(Money.cash(150_001));
    }

    @Test
    void hubPricingRejectsNonsense() {
        assertThatThrownBy(() -> new HubPricing(0, BigDecimal.ONE, BigDecimal.ONE))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new HubPricing(1, new BigDecimal("-0.01"), BigDecimal.ONE))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HUB_PRICING.priceFor(-1, 1)).isInstanceOf(InvariantViolationException.class);
    }

    // --- discount curve ---------------------------------------------------------------------------

    @ParameterizedTest(name = "n = {0} -> {1} %")
    @CsvSource({"0, 70", "1, 60", "2, 51", "3, 43", "4, 37", "5, 31", "10, 14", "20, 3", "30, 1", "31, 0",
            "100, 0", "10000, 0"})
    void discountShrinksWithEveryRouteOpenedDownToZero(int n, int percent) {
        assertThat(DISCOUNT.percentFor(n)).isEqualTo(percent);
    }

    @Test
    void discountNeverGoesBelowTheFloor() {
        DiscountCurve floored = new DiscountCurve(70, new BigDecimal("0.85"), 5);
        assertThat(floored.percentFor(0)).isEqualTo(70);
        assertThat(floored.percentFor(20)).isEqualTo(5);
        assertThat(floored.percentFor(1_000)).isEqualTo(5);
    }

    @Test
    void discountCurveRejectsNonsense() {
        assertThatThrownBy(() -> new DiscountCurve(100, new BigDecimal("0.85"), 0))
                .isInstanceOf(InvariantViolationException.class); // a free route would be a zero debit
        assertThatThrownBy(() -> new DiscountCurve(70, BigDecimal.ZERO, 0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new DiscountCurve(70, new BigDecimal("1.1"), 0))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new DiscountCurve(70, BigDecimal.ONE, 71)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> DISCOUNT.percentFor(-1)).isInstanceOf(InvariantViolationException.class);
    }

    // --- route quote and minimum distance ---------------------------------------------------------

    @Test
    void quoteIsTheGrossPriceMinusTheDiscount() {
        RouteQuote first = ROUTE_PRICING.quote(5_479, 0);

        assertThat(first.distanceKm()).isEqualTo(5_479);
        assertThat(first.grossPrice()).isEqualTo(PRICING.openingCost(5_479)).isEqualTo(Money.cash(597_900));
        assertThat(first.discountPercent()).isEqualTo(70);
        assertThat(first.price()).isEqualTo(Money.cash(179_370));
        assertThat(first.routesOpenedAtHub()).isZero();
        assertThat(first.nextDiscountPercent()).isEqualTo(60);

        RouteQuote late = ROUTE_PRICING.quote(5_479, 50);
        assertThat(late.discountPercent()).isZero();
        assertThat(late.price()).isEqualTo(late.grossPrice());
        assertThat(late.nextDiscountPercent()).isZero();
    }

    @Test
    void thePlayerPaysAnyFractionOfTheDiscount() {
        RoutePricing odd = new RoutePricing(new com.airlinemanager.network.domain.model.PricingRule(1, 0), DISCOUNT, 0);
        // 1 × 70 % = 0.7 off, rounded down to 0: the player pays the whole unit
        assertThat(odd.quote(0, 0).price()).isEqualTo(Money.cash(1));
    }

    @Test
    void ninetyNineKilometresIsTooClose() {
        assertThatThrownBy(() -> ROUTE_PRICING.requireFarEnough(A, B, 99))
                .isInstanceOf(TooCloseException.class)
                .hasFieldOrPropertyWithValue("code", "network.too_close");
    }

    @Test
    void oneHundredKilometresIsFarEnough() {
        ROUTE_PRICING.requireFarEnough(A, B, 100);
        ROUTE_PRICING.requireFarEnough(A, B, 15_000);
    }

    // --- audit fee and result ----------------------------------------------------------------------

    @Test
    void auditFeeIsTenThousandPerStarOfTheDestination() {
        assertThat(AUDIT_PRICING.feeFor(SHJ_PROFILE.market())).isEqualTo(Money.cash(30_000));
        assertThat(AUDIT_PRICING.feeFor(DXB_PROFILE.market())).isEqualTo(Money.cash(50_000));
    }

    @Test
    void routeCategoryIsTheLowerRunwayCategory() {
        assertThat(AuditResult.routeCategory(DXB_PROFILE.market(), JFK_PROFILE.market())).isEqualTo(9);
        assertThat(AuditResult.routeCategory(SHJ_PROFILE.market(), DXB_PROFILE.market())).isEqualTo(8);
    }

    // --- demand ------------------------------------------------------------------------------------

    @Test
    void demandIsProportionalToTheGeometricMeanAndFallsWithDistance() {
        assertThat(DEMAND.totalFor(1_000_000, 1_000_000, 0)).isEqualTo(1_000);
        assertThat(DEMAND.totalFor(1_000_000, 1_000_000, 1_000)).isEqualTo(500);
        assertThat(DEMAND.totalFor(4_000_000, 1_000_000, 0)).isEqualTo(2_000);
        assertThat(DEMAND.totalFor(0, 87_000_000, 500)).isZero();
    }

    @Test
    void demandSplitIsEightyFifteenFive() {
        assertThat(DEMAND.split(1_000)).isEqualTo(new WeeklyDemand(800, 150, 50));
        // floors for business and first; economy takes the rest
        assertThat(DEMAND.split(7)).isEqualTo(new WeeklyDemand(6, 1, 0));
    }

    @Test
    void demandSplitAlwaysSumsToTheTotal() {
        LongStream.concat(LongStream.rangeClosed(0, 2_000), LongStream.of(12_877, 999_999_999L))
                .forEach(total -> assertThat(DEMAND.split(total).total()).isEqualTo(total));
        WeeklyDemand dxbLhr = DEMAND.estimate(DXB_PROFILE.market(), Fixtures.LHR_PROFILE.market(), 5_479);
        assertThat(dxbLhr.total()).isBetween(12_800L, 12_950L);
        assertThat(dxbLhr.total()).isEqualTo(dxbLhr.economy() + dxbLhr.business() + dxbLhr.first());
    }

    @Test
    void demandEstimatorRejectsSharesThatDoNotAddUp() {
        assertThatThrownBy(() -> new DemandEstimator(0.001, 80, 15, 6)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new DemandEstimator(-1, 80, 15, 5)).isInstanceOf(InvariantViolationException.class);
    }
}
