package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.model.AircraftFlights;
import com.airlinemanager.operations.domain.model.CostModel;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.SeatClass;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.COSTS;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.TERMS;
import static org.assertj.core.api.Assertions.assertThat;

class CostAndRouteDayTest {

    private static final Fares REFERENCE = new Fares(130, 338, 585);

    @Test
    void aircraftCostIsFlightHoursTimesCabinUnitsPlusDepartureFeesPerLeg() {
        assertThat(CostModel.flightHours(2, 1000, 800)).isEqualByComparingTo("5");
        // 30 × 100 × 5 + 250 × 2 × 2
        assertThat(COSTS.aircraftCost(100, 2, 1000, 800)).isEqualByComparingTo("16000");
        assertThat(COSTS.handling(BigDecimal.valueOf(200))).isEqualByComparingTo("1200");
    }

    @Test
    void costsRoundHalfDownInThePlayersFavour() {
        assertThat(CostModel.round(new BigDecimal("0.5"))).isZero();
        assertThat(CostModel.round(new BigDecimal("1.5"))).isEqualTo(1);
        assertThat(CostModel.round(new BigDecimal("1.500001"))).isEqualTo(2);
    }

    @Test
    void cabinUnitsWeighPremiumSeats() {
        assertThat(new Seats(100, 10, 5).cabinUnits()).isEqualTo(100 + 20 + 15);
    }

    @Test
    void oneFullAircraftAtReferenceFares() {
        RouteDayCalculator.RouteDay day = CALCULATOR.compute(TERMS, REFERENCE,
                List.of(new AircraftFlights(AIRCRAFT, new Seats(100, 0, 0), 100, 800, 1000, 1)));

        assertThat(day.classes().economy()).isEqualTo(new RouteDayCalculator.ClassDay(857, 100, 100));
        assertThat(day.classes().business()).isEqualTo(new RouteDayCalculator.ClassDay(102, 0, 0));
        assertThat(day.classes().first()).isEqualTo(new RouteDayCalculator.ClassDay(25, 0, 0));
        assertThat(day.revenue()).isEqualTo(2 * 100 * 130);
        assertThat(day.passengers()).isEqualTo(200);
        // handling 6 × 200 + 30 × 100 × 2.5 h + 250 × 2
        assertThat(day.costs()).isEqualTo(1200 + 7500 + 500);
        assertThat(day.profit()).isEqualTo(26000 - 9200);
        assertThat(day.flew()).isTrue();
    }

    @Test
    void carriedIsTheSmallerOfDemandAndSeats() {
        Fares highEconomy = new Fares(230, 338, 585); // 197 economy passengers a day
        RouteDayCalculator.RouteDay day = CALCULATOR.compute(TERMS, highEconomy, List.of(
                new AircraftFlights(AIRCRAFT, new Seats(100, 0, 0), 100, 800, 1000, 1),
                new AircraftFlights(OTHER_AIRCRAFT, new Seats(300, 0, 0), 300, 800, 1000, 1)));

        assertThat(day.classes().get(SeatClass.ECONOMY)).isEqualTo(new RouteDayCalculator.ClassDay(197, 400, 197));
        assertThat(day.revenue()).isEqualTo(2 * 197 * 230);
    }

    @Test
    void everyAircraftOfARouteGetsTheSameLoadFactor() {
        Fares highEconomy = new Fares(230, 338, 585);
        RouteDayCalculator.RouteDay day = CALCULATOR.compute(TERMS, highEconomy, List.of(
                new AircraftFlights(AIRCRAFT, new Seats(100, 0, 0), 100, 800, 1000, 1),
                new AircraftFlights(OTHER_AIRCRAFT, new Seats(300, 0, 0), 300, 800, 1000, 1)));

        // 197 passengers over 400 seats: 49.25 and 147.75 each way
        assertThat(day.aircraft().get(0).revenue()).isEqualByComparingTo("22655");
        assertThat(day.aircraft().get(1).revenue()).isEqualByComparingTo("67965");
        BigDecimal shares = day.aircraft().get(0).revenue().add(day.aircraft().get(1).revenue());
        assertThat(shares).isEqualByComparingTo(BigDecimal.valueOf(day.revenue()));
        BigDecimal shareCosts = day.aircraft().get(0).costs().add(day.aircraft().get(1).costs());
        assertThat(shareCosts).isEqualByComparingTo(day.exactCosts());
    }

    @Test
    void anIdleAircraftCostsNothing() {
        RouteDayCalculator.RouteDay day = CALCULATOR.compute(TERMS, REFERENCE,
                List.of(new AircraftFlights(AIRCRAFT, new Seats(100, 0, 0), 100, 800, 1000, 0)));
        assertThat(day.revenue()).isZero();
        assertThat(day.costs()).isZero();
        assertThat(day.flew()).isFalse();
    }
}
