package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.WorldTestData;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.AnnualPassengers;
import com.airlinemanager.world.domain.model.MarketSize;
import com.airlinemanager.world.domain.model.MarketSizeRule;
import com.airlinemanager.world.domain.model.TaxPerFlightRule;
import com.airlinemanager.world.domain.model.TrafficStarsRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Market size 1..10 (ADR 0023): every default threshold and its neighbours, custom rules, invariants. */
class MarketSizeRuleTest {

    static AnnualPassengers pax(long value) {
        return new AnnualPassengers(value);
    }

    @ParameterizedTest(name = "{0} passengers -> size {1}")
    @CsvSource({
            "0, 1",
            "1, 1",
            "999999, 1",
            "1000000, 2",
            "2499999, 2",
            "2500000, 3",
            "4999999, 3",
            "5000000, 4",
            "7999999, 4",
            "8000000, 5",
            "13999999, 5",
            "14000000, 6",
            "19999999, 6",
            "20000000, 7",
            "28999999, 7",
            "29000000, 8",
            "40999999, 8",
            "41000000, 9",
            "56999999, 9",
            "57000000, 10",
            "92000000, 10",
            "1000000000, 10"
    })
    void defaultThresholds(long passengers, int size) {
        assertThat(MarketSizeRule.DEFAULT.sizeFor(pax(passengers))).isEqualTo(new MarketSize(size));
    }

    @Test
    void defaultThresholdsAreTheAdrValues() {
        assertThat(MarketSizeRule.DEFAULT.thresholds()).containsExactly(1_000_000L, 2_500_000L, 5_000_000L,
                8_000_000L, 14_000_000L, 20_000_000L, 29_000_000L, 41_000_000L, 57_000_000L);
    }

    @Test
    void customThresholdsAreUsedAtEveryBoundary() {
        MarketSizeRule rule = new MarketSizeRule(List.of(10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L));
        assertThat(rule.sizeFor(pax(9)).value()).isEqualTo(1);
        for (int size = 2; size <= 10; size++) {
            long threshold = (size - 1) * 10L;
            assertThat(rule.sizeFor(pax(threshold - 1)).value()).as("below %d", threshold).isEqualTo(size - 1);
            assertThat(rule.sizeFor(pax(threshold)).value()).as("at %d", threshold).isEqualTo(size);
        }
    }

    @Test
    void thresholdsMustBeNinePositiveAndStrictlyIncreasing() {
        assertThatThrownBy(() -> new MarketSizeRule(null)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_market_size_rule");
        assertThatThrownBy(() -> new MarketSizeRule(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketSizeRule(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketSizeRule(List.of(0L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketSizeRule(List.of(1L, 2L, 3L, 4L, 4L, 6L, 7L, 8L, 9L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketSizeRule(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 9L, 8L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketSizeRule(Arrays.asList(1L, 2L, 3L, 4L, null, 6L, 7L, 8L, 9L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> MarketSizeRule.DEFAULT.sizeFor(null)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void theRuleKeepsItsOwnCopy() {
        List<Long> thresholds = new ArrayList<>(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L));
        MarketSizeRule rule = new MarketSizeRule(thresholds);
        thresholds.set(0, 100L);
        assertThat(rule.sizeFor(pax(1)).value()).isEqualTo(2);
    }

    @Test
    void sizesAreOneToTen() {
        assertThat(new MarketSize(1).value()).isEqualTo(1);
        assertThat(new MarketSize(10).value()).isEqualTo(10);
        assertThatThrownBy(() -> new MarketSize(0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_market_size");
        assertThatThrownBy(() -> new MarketSize(11)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void marketSizeOfAnAirport() {
        assertThat(AirportMarketRules.DEFAULT.marketSizeOf(WorldTestData.dxb())).isEqualTo(new MarketSize(10));
        assertThat(AirportMarketRules.DEFAULT.marketSize()).isEqualTo(MarketSizeRule.DEFAULT);
        assertThat(new AirportMarketRules(TrafficStarsRule.DEFAULT, TaxPerFlightRule.DEFAULT).marketSize())
                .as("the ADR 0014 constructor keeps the default size rule").isEqualTo(MarketSizeRule.DEFAULT);
        assertThatThrownBy(() -> new AirportMarketRules(TrafficStarsRule.DEFAULT, TaxPerFlightRule.DEFAULT, null))
                .isInstanceOf(InvariantViolationException.class);
    }
}
