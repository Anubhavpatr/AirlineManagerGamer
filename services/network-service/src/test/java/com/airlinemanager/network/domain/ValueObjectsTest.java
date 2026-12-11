package com.airlinemanager.network.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PricingRule;
import com.airlinemanager.network.domain.model.RouteId;
import org.junit.jupiter.api.Test;

import static com.airlinemanager.network.domain.Fixtures.DXB;
import static com.airlinemanager.network.domain.Fixtures.JFK;
import static com.airlinemanager.network.domain.Fixtures.LHR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ValueObjectsTest {

    // --- distance --------------------------------------------------------------------------------

    @Test
    void greatCircleDistanceOfKnownCityPairs() {
        // Published great-circle distances: DXB-LHR ≈ 5,480 km, LHR-JFK ≈ 5,540 km.
        assertThat(DXB.location().distanceKmTo(LHR.location())).isBetween(5_460L, 5_500L);
        assertThat(LHR.location().distanceKmTo(JFK.location())).isBetween(5_520L, 5_570L);
    }

    @Test
    void distanceIsSymmetricAndZeroToItself() {
        assertThat(DXB.location().distanceKmTo(LHR.location())).isEqualTo(LHR.location().distanceKmTo(DXB.location()));
        assertThat(DXB.location().distanceKmTo(DXB.location())).isZero();
    }

    @Test
    void distanceAcrossTheAntimeridianAndBetweenPoles() {
        // 1° of longitude on the equator ≈ 111.2 km, also across ±180°.
        assertThat(new Coordinates(0, 179.5).distanceKmTo(new Coordinates(0, -179.5))).isEqualTo(111);
        // Pole to pole = half the circumference: π × 6371 ≈ 20,015 km.
        assertThat(new Coordinates(90, 0).distanceKmTo(new Coordinates(-90, 0))).isEqualTo(20_015);
    }

    @Test
    void coordinatesMustBeOnTheGlobe() {
        assertThatThrownBy(() -> new Coordinates(91, 0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Coordinates(0, -180.1)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new Coordinates(Double.NaN, 0)).isInstanceOf(InvariantViolationException.class);
    }

    // --- pricing -----------------------------------------------------------------------------------

    @Test
    void openingCostIsBasePlusRatePerKm() {
        PricingRule rule = new PricingRule(50_000, 100);

        assertThat(rule.openingCost(0)).isEqualTo(Money.cash(50_000));
        assertThat(rule.openingCost(5_479)).isEqualTo(Money.cash(50_000 + 547_900));
    }

    @Test
    void pricingRejectsNegativeNumbersAndOverflow() {
        assertThatThrownBy(() -> new PricingRule(-1, 100)).hasFieldOrPropertyWithValue("code", "network.invalid_pricing_rule");
        assertThatThrownBy(() -> new PricingRule(0, -1)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new PricingRule(1, Long.MAX_VALUE).openingCost(2))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new PricingRule(1, 1).openingCost(-1)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void moneyIsNeverNegative() {
        assertThatThrownBy(() -> Money.cash(-1)).hasFieldOrPropertyWithValue("code", "network.invalid_amount");
    }

    // --- IATA and pairs ------------------------------------------------------------------------

    @Test
    void iataIsThreeUpperCaseLettersAndParsingIsLenient() {
        assertThat(Iata.parse(" dxb ")).isEqualTo(new Iata("DXB"));
        assertThatThrownBy(() -> new Iata("dxb")).hasFieldOrPropertyWithValue("code", "network.invalid_iata");
        assertThatThrownBy(() -> Iata.parse("DUBAI")).hasFieldOrPropertyWithValue("code", "network.invalid_iata");
        assertThatThrownBy(() -> Iata.parse(null)).hasFieldOrPropertyWithValue("code", "network.invalid_iata");
    }

    @Test
    void airportPairIsUnordered() {
        AirportPair there = AirportPair.of(new Iata("LHR"), new Iata("DXB"));
        AirportPair back = AirportPair.of(new Iata("DXB"), new Iata("LHR"));

        assertThat(there).isEqualTo(back);
        assertThat(there.first()).isEqualTo(new Iata("DXB"));
        assertThat(there.key()).isEqualTo("DXB-LHR");
    }

    @Test
    void airportPairNeedsTwoDifferentAirports() {
        assertThatThrownBy(() -> AirportPair.of(new Iata("DXB"), new Iata("DXB")))
                .isInstanceOf(SameAirportException.class)
                .hasFieldOrPropertyWithValue("code", "network.same_airport");
        assertThatThrownBy(() -> new AirportPair(new Iata("LHR"), new Iata("DXB")))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void cancelReasonIsALowercaseDottedCode() {
        assertThat(new CancelReason("wallet.insufficient_funds").code()).isEqualTo(CancelReason.INSUFFICIENT_FUNDS);
        assertThat(CancelReason.TIMEOUT.code()).isEqualTo("network.payment_timeout");
        assertThatThrownBy(() -> new CancelReason("Not A Code")).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new CancelReason(null)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void routeIdParsing() {
        assertThatThrownBy(() -> RouteId.of("nope")).hasFieldOrPropertyWithValue("code", "network.invalid_route_id");
    }
}
