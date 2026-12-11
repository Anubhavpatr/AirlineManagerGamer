package com.airlinemanager.world.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.world.domain.model.RunwayCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RunwayCategoryTest {

    @ParameterizedTest(name = "{0} m -> category {1}")
    @CsvSource({
            "0, 1", "1, 1", "999, 1",
            "1000, 2", "1299, 2",
            "1300, 3", "1599, 3",
            "1600, 4", "1899, 4",
            "1900, 5", "2199, 5",
            "2200, 6", "2499, 6",
            "2500, 7", "2799, 7",
            "2800, 8", "3099, 8",
            "3100, 9", "3399, 9",
            "3400, 10", "4447, 10", "10000, 10"
    })
    void categoryAtEveryBoundary(int meters, int category) {
        assertThat(RunwayCategory.forRunwayMeters(meters).value()).isEqualTo(category);
    }

    @Test
    void thresholdsAreMonotonicAndRoundTrip() {
        int previous = -1;
        for (int n = RunwayCategory.MIN; n <= RunwayCategory.MAX; n++) {
            int min = new RunwayCategory(n).minimumRunwayMeters();
            assertThat(min).isGreaterThan(previous);
            assertThat(RunwayCategory.forRunwayMeters(min).value()).isEqualTo(n);
            previous = min;
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 11, -1})
    void outOfRangeCategoryIsRejected(int value) {
        assertThatThrownBy(() -> new RunwayCategory(value)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "world.invalid_runway_category");
    }

    @Test
    void negativeRunwayIsRejected() {
        assertThatThrownBy(() -> RunwayCategory.forRunwayMeters(-1)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void airportDerivesItsCategory() {
        assertThat(AirportTest.dxb(4447).runwayCategory()).isEqualTo(new RunwayCategory(10));
        assertThat(AirportTest.dxb(1299).runwayCategory()).isEqualTo(new RunwayCategory(2));
        assertThat(AirportTest.dxb(1).runwayCategory()).isEqualTo(new RunwayCategory(1));
    }
}
