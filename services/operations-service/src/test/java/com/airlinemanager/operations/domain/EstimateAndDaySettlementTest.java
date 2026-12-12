package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.MarketEstimate;
import com.airlinemanager.operations.domain.model.PerClass;
import com.airlinemanager.operations.domain.model.RouteDayLine;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.Seats;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY_10;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static com.airlinemanager.operations.domain.Fixtures.openMarket;
import static com.airlinemanager.operations.domain.Fixtures.segment;
import static org.assertj.core.api.Assertions.assertThat;

class EstimateAndDaySettlementTest {

    private static final Fares REFERENCE = new Fares(130, 338, 585);
    private static final Instant LONG_AGO = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void theEstimateAveragesTheWeekPerDay() {
        MarketEstimate estimate = ESTIMATOR.estimate(TERMS, REFERENCE, List.of(segment(TWICE_A_WEEK, LONG_AGO)));

        assertThat(estimate.referenceFares()).isEqualTo(REFERENCE);
        assertThat(estimate.demandPerDay()).isEqualTo(new PerClass<>(857L, 102L, 25L));
        assertThat(estimate.offeredSeatsPerDay()).isEqualTo(new PerClass<>(28L, 0L, 0L));
        assertThat(estimate.loadFactor().economy()).isEqualByComparingTo("1");
        assertThat(estimate.loadFactor().business()).isEqualByComparingTo(BigDecimal.ZERO);
        // two days of 16,800 profit a week
        assertThat(estimate.estimatedDailyProfit()).isEqualTo(4800);
        assertThat(estimate.aircraft()).singleElement().satisfies(a -> {
            assertThat(a.aircraftId()).isEqualTo(AIRCRAFT);
            assertThat(a.departuresPerWeek()).isEqualTo(2);
            assertThat(a.estimatedDailyProfit()).isEqualTo(4800);
        });
    }

    @Test
    void withoutAircraftAMarketShowsDemandOnly() {
        MarketEstimate estimate = ESTIMATOR.estimate(TERMS, REFERENCE, List.of());
        assertThat(estimate.offeredSeatsPerDay()).isEqualTo(new PerClass<>(0L, 0L, 0L));
        assertThat(estimate.estimatedDailyProfit()).isZero();
        assertThat(estimate.aircraft()).isEmpty();
    }

    @Test
    void aDayIsPricedWithTheFaresValidThatDay() {
        RouteMarket market = openMarket(MONDAY_10.minus(Duration.ofDays(7)));
        market.changeFares(new Fares(100, 338, 585), DEMAND, Duration.ofDays(1), MONDAY_10, NOW);
        FlownSegment flying = segment(TWICE_A_WEEK, LONG_AGO);
        DaySettlement settlement = new DaySettlement(CALCULATOR);

        DaySettlement.Lines monday = settlement.linesFor(MONDAY, List.of(flying), Map.of(ROUTE, market));
        DaySettlement.Lines nextMonday = settlement.linesFor(MONDAY.plusDays(7), List.of(flying), Map.of(ROUTE, market));

        assertThat(monday.lines()).singleElement().isEqualTo(new RouteDayLine(ROUTE, 200, 26000, 9200));
        assertThat(nextMonday.lines()).singleElement().isEqualTo(new RouteDayLine(ROUTE, 200, 20000, 9200));
        assertThat(settlement.linesFor(MONDAY.plusDays(1), List.of(flying), Map.of(ROUTE, market)).lines())
                .as("Tuesday: no departures").isEmpty();
    }

    @Test
    void routesWithoutAKnownMarketAreLeftOutAndReported() {
        FlownSegment unknown = segment(OTHER_AIRCRAFT, OTHER_ROUTE, new Seats(50, 0, 0), TWICE_A_WEEK, LONG_AGO);
        FlownSegment tombstoned = segment(AIRCRAFT, ROUTE, new Seats(50, 0, 0), TWICE_A_WEEK, LONG_AGO);
        Map<RouteId, RouteMarket> markets = Map.of(ROUTE, RouteMarket.tombstone(ROUTE, PLAYER, LONG_AGO));

        DaySettlement.Lines lines = new DaySettlement(CALCULATOR).linesFor(MONDAY, List.of(unknown, tombstoned), markets);

        assertThat(lines.lines()).isEmpty();
        assertThat(lines.routesWithoutMarket()).containsExactlyInAnyOrder(ROUTE, OTHER_ROUTE);
    }
}
