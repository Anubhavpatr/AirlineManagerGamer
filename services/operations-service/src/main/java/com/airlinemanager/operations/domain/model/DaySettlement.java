package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Derives the route lines of one player's game day from the stored replica history and the fares
 * valid at the start of that day (ADR 0017). Pure and reproducible: the same history gives the same
 * lines. A route that flew but whose market is unknown (or a tombstone) is left out and reported.
 */
public final class DaySettlement {

    private final RouteDayCalculator calculator;

    public DaySettlement(RouteDayCalculator calculator) {
        this.calculator = Preconditions.requireNonNull(calculator, DemandModel.INVALID, "calculator is required");
    }

    /** @param routesWithoutMarket routes flown that day that could not be priced (WARN) */
    public record Lines(List<RouteDayLine> lines, List<RouteId> routesWithoutMarket) {
    }

    public Lines linesFor(LocalDate day, List<FlownSegment> segments, Map<RouteId, RouteMarket> markets) {
        return linesFor(day, segments, markets, DayEffects.NEUTRAL);
    }

    /** The day's lines with the characteristics' bonuses and the spending level's costs (round 9, B3 and B4). */
    public Lines linesFor(LocalDate day, List<FlownSegment> segments, Map<RouteId, RouteMarket> markets,
                          DayEffects effects) {
        Preconditions.requireNonNull(day, DailyResult.INVALID, "day is required");
        Map<RouteId, List<AircraftFlights>> flown = new LinkedHashMap<>();
        for (FlownSegment s : segments) {
            int departures = s.departuresOn(day);
            if (departures > 0) {
                flown.computeIfAbsent(s.routeId(), r -> new ArrayList<>()).add(AircraftFlights.of(s, departures));
            }
        }
        List<RouteDayLine> lines = new ArrayList<>();
        List<RouteId> unknown = new ArrayList<>();
        flown.forEach((routeId, flights) -> {
            RouteMarket market = markets.get(routeId);
            if (market == null || market.isTombstone() || market.faresOn(day).isEmpty()) {
                unknown.add(routeId);
                return;
            }
            RouteDayCalculator.RouteDay routeDay = calculator.compute(market.terms(), market.faresOn(day).get(), flights,
                    effects);
            lines.add(new RouteDayLine(routeId, routeDay.passengers(), routeDay.revenue(), routeDay.costs()));
        });
        return new Lines(List.copyOf(lines), List.copyOf(unknown));
    }

    /**
     * What each aircraft flew on {@code day} for the characteristics (round 9 brief, B4): its cabin, the
     * departures that day, its weekly departures and round trip, and its route's fares valid at the start of the
     * day with the reference fares. Segments on unknown or closed-before-pricing routes are left out, as in
     * {@link #linesFor}.
     */
    public List<FlightSample> flightsOn(LocalDate day, List<FlownSegment> segments, Map<RouteId, RouteMarket> markets) {
        Preconditions.requireNonNull(day, DailyResult.INVALID, "day is required");
        List<FlightSample> samples = new ArrayList<>();
        for (FlownSegment s : segments) {
            int departures = s.departuresOn(day);
            RouteMarket market = markets.get(s.routeId());
            if (departures == 0 || market == null || market.isTombstone() || market.faresOn(day).isEmpty()) {
                continue;
            }
            samples.add(new FlightSample(s.seats(), s.cabinUnits(), departures, s.departures().perWeek(),
                    s.roundTripMinutes(), market.faresOn(day).get(),
                    calculator.demandModel().referenceFares(market.terms().distanceKm())));
        }
        return List.copyOf(samples);
    }
}
