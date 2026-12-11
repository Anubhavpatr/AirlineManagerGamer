package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.TaxPerFlight;
import com.airlinemanager.world.domain.model.TaxPerFlightRule;
import com.airlinemanager.world.domain.model.TrafficStars;
import com.airlinemanager.world.domain.model.TrafficStarsRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Traffic stars and tax per flight (ADR 0014): every threshold and its neighbours. */
class AirportMarketRulesTest {

    static AnnualPassengers pax(long value) {
        return new AnnualPassengers(value);
    }

    // --- AnnualPassengers --------------------------------------------------------------------------

    @Test
    void annualPassengersRange() {
        assertThat(pax(0).value()).isZero();
        assertThat(pax(AnnualPassengers.MAX).value()).isEqualTo(1_000_000_000L);
        assertThatThrownBy(() -> pax(-1)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_annual_passengers");
        assertThatThrownBy(() -> pax(AnnualPassengers.MAX + 1)).isInstanceOf(InvariantViolationException.class);
    }

    // --- TrafficStars --------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0} passengers -> {1} stars")
    @CsvSource({
            "0, 1",
            "1, 1",
            "4999999, 1",
            "5000000, 2",
            "14999999, 2",
            "15000000, 3",
            "29999999, 3",
            "30000000, 4",
            "59999999, 4",
            "60000000, 5",
            "104000000, 5",
            "1000000000, 5"
    })
    void defaultStarThresholds(long passengers, int stars) {
        assertThat(TrafficStarsRule.DEFAULT.starsFor(pax(passengers))).isEqualTo(new TrafficStars(stars));
    }

    @Test
    void defaultThresholdsAreTheAdrValues() {
        assertThat(TrafficStarsRule.DEFAULT).isEqualTo(
                new TrafficStarsRule(5_000_000, 15_000_000, 30_000_000, 60_000_000));
    }

    @Test
    void customThresholdsAreUsed() {
        TrafficStarsRule rule = new TrafficStarsRule(10, 20, 30, 40);
        assertThat(rule.starsFor(pax(9)).value()).isEqualTo(1);
        assertThat(rule.starsFor(pax(10)).value()).isEqualTo(2);
        assertThat(rule.starsFor(pax(39)).value()).isEqualTo(4);
        assertThat(rule.starsFor(pax(40)).value()).isEqualTo(5);
    }

    @Test
    void thresholdsMustBePositiveAndStrictlyIncreasing() {
        assertThatThrownBy(() -> new TrafficStarsRule(0, 20, 30, 40)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_traffic_stars_rule");
        assertThatThrownBy(() -> new TrafficStarsRule(10, 10, 30, 40)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new TrafficStarsRule(10, 20, 20, 40)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new TrafficStarsRule(10, 20, 30, 30)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new TrafficStarsRule(40, 30, 20, 10)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> TrafficStarsRule.DEFAULT.starsFor(null)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void starsAreOneToFive() {
        assertThat(new TrafficStars(1).value()).isEqualTo(1);
        assertThat(new TrafficStars(5).value()).isEqualTo(5);
        assertThatThrownBy(() -> new TrafficStars(0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_traffic_stars");
        assertThatThrownBy(() -> new TrafficStars(6)).isInstanceOf(InvariantViolationException.class);
    }

    // --- TaxPerFlight --------------------------------------------------------------------------------

    @ParameterizedTest(name = "{0} passengers -> {1} CASH")
    @CsvSource({
            "0, 500",
            "19999, 500",
            "20000, 501",
            "39999, 501",
            "40000, 502",
            "5000000, 750",
            "92000000, 5100",
            "1000000000, 50500"
    })
    void defaultTaxIs500PlusOnePer20000PassengersRoundedDown(long passengers, long tax) {
        assertThat(TaxPerFlightRule.DEFAULT.taxFor(pax(passengers))).isEqualTo(new TaxPerFlight(tax));
    }

    @Test
    void customTaxRuleIsUsed() {
        assertThat(new TaxPerFlightRule(0, 1).taxFor(pax(7)).amount()).isEqualTo(7);
        assertThat(new TaxPerFlightRule(100, 1_000).taxFor(pax(2_999)).amount()).isEqualTo(102);
    }

    @Test
    void taxRuleAndTaxInvariants() {
        assertThatThrownBy(() -> new TaxPerFlightRule(-1, 20_000)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_tax_per_flight_rule");
        assertThatThrownBy(() -> new TaxPerFlightRule(500, 0)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> TaxPerFlightRule.DEFAULT.taxFor(null)).isInstanceOf(InvariantViolationException.class);
        assertThat(new TaxPerFlight(0).amount()).isZero();
        assertThatThrownBy(() -> new TaxPerFlight(-1)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_tax_per_flight");
    }

    // --- AirportMarketRules --------------------------------------------------------------------------

    @Test
    void marketFiguresOfAnAirport() {
        AirportMarketRules rules = AirportMarketRules.DEFAULT;
        assertThat(rules.trafficStarsOf(WorldTestData.dxb())).isEqualTo(new TrafficStars(5));
        assertThat(rules.taxPerFlightOf(WorldTestData.dxb())).isEqualTo(new TaxPerFlight(5_100));
        assertThatThrownBy(() -> new AirportMarketRules(null, TaxPerFlightRule.DEFAULT))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new AirportMarketRules(TrafficStarsRule.DEFAULT, null))
                .isInstanceOf(InvariantViolationException.class);
    }
}
