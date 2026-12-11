package com.airlinemanager.world.config;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import com.airlinemanager.world.domain.model.TaxPerFlightRule;
import com.airlinemanager.world.domain.model.TrafficStarsRule;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketPropertiesTest {

    @Test
    void missingValuesFallBackToTheDefaults() {
        assertThat(new MarketProperties(null, null, null).toRules()).isEqualTo(AirportMarketRules.DEFAULT);
    }

    @Test
    void configuredValuesAreUsed() {
        AirportMarketRules rules = new MarketProperties(List.of(1L, 2L, 3L, 4L), 10L, 100L).toRules();
        assertThat(rules.trafficStars()).isEqualTo(new TrafficStarsRule(1, 2, 3, 4));
        assertThat(rules.taxPerFlight()).isEqualTo(new TaxPerFlightRule(10, 100));
    }

    @Test
    void invalidValuesStopTheStartUp() {
        assertThatThrownBy(() -> new MarketProperties(List.of(1L, 2L, 3L), null, null).toRules())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MarketProperties(List.of(4L, 3L, 2L, 1L), null, null).toRules())
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new MarketProperties(null, null, 0L).toRules())
                .isInstanceOf(InvariantViolationException.class);
    }
}
