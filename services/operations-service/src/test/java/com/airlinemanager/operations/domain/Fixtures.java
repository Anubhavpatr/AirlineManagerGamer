package com.airlinemanager.operations.domain;

import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.CostModel;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.HubId;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketEstimator;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketTerms;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.StudyPricing;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Shared test data. 2026-12-14 is a Monday. */
public final class Fixtures {

    public static final PlayerId PLAYER = PlayerId.of("11111111-1111-4111-8111-111111111111");
    public static final PlayerId OTHER_PLAYER = PlayerId.of("22222222-2222-4222-8222-222222222222");
    public static final RouteId ROUTE = RouteId.of("33333333-3333-4333-8333-333333333333");
    public static final RouteId OTHER_ROUTE = RouteId.of("44444444-4444-4444-8444-444444444444");
    public static final HubId HUB = HubId.of("55555555-5555-4555-8555-555555555555");
    public static final AircraftId AIRCRAFT = AircraftId.of("66666666-6666-4666-8666-666666666666");
    public static final AircraftId OTHER_AIRCRAFT = AircraftId.of("77777777-7777-4777-8777-777777777777");
    public static final Iata FROM = new Iata("AAA");
    public static final Iata TO = new Iata("BBB");

    public static final LocalDate MONDAY = LocalDate.parse("2026-12-14");
    public static final LocalDate SUNDAY = LocalDate.parse("2026-12-20");
    public static final Instant MONDAY_10 = Instant.parse("2026-12-14T10:00:00Z");
    public static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    /** 1,000 km between two size-10 airports: base 6,000 / 720 / 180, reference fares 130 / 338 / 585. */
    public static final MarketTerms TERMS = new MarketTerms(1000, new MarketSize(10), new MarketSize(10));

    public static final DemandModel DEMAND = DemandModel.defaults();
    public static final CostModel COSTS = CostModel.defaults();
    public static final RouteDayCalculator CALCULATOR = new RouteDayCalculator(DEMAND, COSTS);
    public static final MarketEstimator ESTIMATOR = new MarketEstimator(CALCULATOR);
    public static final StudyPricing PRICING = new StudyPricing(5000, 10000);

    /** Monday 10:00, Wednesday 10:00. */
    public static final WeeklyDepartures TWICE_A_WEEK = WeeklyDepartures.of(List.of(600, 2 * 1440 + 600));

    private Fixtures() {
    }

    public static RouteMarket openMarket(Instant gameNow) {
        return RouteMarket.open(ROUTE, PLAYER, HUB, FROM, TO, TERMS, DEMAND, gameNow);
    }

    /** 100 economy seats (100 cabin units), 800 km/h, on {@link #ROUTE}. */
    public static FlownSegment segment(WeeklyDepartures departures, Instant fromGame) {
        return segment(AIRCRAFT, ROUTE, new Seats(100, 0, 0), departures, fromGame);
    }

    public static FlownSegment segment(AircraftId aircraft, RouteId route, Seats seats, WeeklyDepartures departures,
                                       Instant fromGame) {
        return new FlownSegment(UUID.randomUUID(), aircraft, route, PLAYER, seats, seats.cabinUnits(), 800, 1000,
                departures, fromGame, null);
    }
}
