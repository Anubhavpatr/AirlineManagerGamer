package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The market view of a route: runs {@link RouteDayCalculator} for each of the seven weekdays with the
 * given supply (the open segments) and fares, and averages per day.
 */
public final class MarketEstimator {

    private static final int DAYS = 7;

    private final RouteDayCalculator calculator;

    public MarketEstimator(RouteDayCalculator calculator) {
        this.calculator = Preconditions.requireNonNull(calculator, DemandModel.INVALID, "calculator is required");
    }

    public DemandModel demandModel() {
        return calculator.demandModel();
    }

    public MarketEstimate estimate(MarketTerms terms, Fares fares, List<FlownSegment> supply) {
        return estimate(terms, fares, supply, DayEffects.NEUTRAL);
    }

    /** With the player's day effects (round 9: characteristics' bonuses and the spending level's costs). */
    public MarketEstimate estimate(MarketTerms terms, Fares fares, List<FlownSegment> supply, DayEffects effects) {
        Preconditions.requireNonNull(supply, FlownSegment.INVALID, "supply is required");
        long[] offered = new long[3];
        long[] carried = new long[3];
        long revenue = 0;
        BigDecimal costs = BigDecimal.ZERO;
        RouteDayCalculator.RouteDay anyDay = null;
        Map<AircraftId, BigDecimal> profitByAircraft = new LinkedHashMap<>();
        Map<AircraftId, Integer> departuresByAircraft = new LinkedHashMap<>();
        for (FlownSegment s : supply) {
            profitByAircraft.putIfAbsent(s.aircraftId(), BigDecimal.ZERO);
            departuresByAircraft.merge(s.aircraftId(), s.departures().perWeek(), Integer::sum);
        }
        for (int weekday = 0; weekday < DAYS; weekday++) {
            List<AircraftFlights> flights = new ArrayList<>();
            for (FlownSegment s : supply) {
                flights.add(AircraftFlights.of(s, s.departures().countOnWeekday(weekday)));
            }
            RouteDayCalculator.RouteDay day = calculator.compute(terms, fares, flights, effects);
            anyDay = day;
            for (SeatClass c : SeatClass.values()) {
                offered[c.ordinal()] += day.classes().get(c).offered();
                carried[c.ordinal()] += day.classes().get(c).carried();
            }
            revenue += day.revenue();
            costs = costs.add(day.exactCosts());
            for (RouteDayCalculator.AircraftShare share : day.aircraft()) {
                profitByAircraft.merge(share.aircraftId(), share.revenue().subtract(share.costs()), BigDecimal::add);
            }
        }
        RouteDayCalculator.RouteDay sample = anyDay;
        long weeklyProfit = revenue - CostModel.round(costs);
        List<MarketEstimate.AircraftEstimate> aircraft = new ArrayList<>();
        profitByAircraft.forEach((id, profit) -> aircraft.add(new MarketEstimate.AircraftEstimate(id,
                departuresByAircraft.get(id),
                profit.divide(BigDecimal.valueOf(DAYS), 0, RoundingMode.FLOOR).longValueExact())));
        return new MarketEstimate(fares, calculator.demandModel().referenceFares(terms.distanceKm()),
                PerClass.of(c -> sample.classes().get(c).demand()),
                PerClass.of(c -> offered[c.ordinal()] / DAYS),
                PerClass.of(c -> offered[c.ordinal()] == 0 ? BigDecimal.ZERO.setScale(4)
                        : BigDecimal.valueOf(carried[c.ordinal()]).divide(BigDecimal.valueOf(offered[c.ordinal()]), 4,
                        RoundingMode.HALF_DOWN)),
                Math.floorDiv(weeklyProfit, DAYS), aircraft);
    }
}
