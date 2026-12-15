package com.airlinemanager.operations.domain.model;

import com.airlinemanager.domaincore.Preconditions;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * One route on one game day (ADR 0017): the same function serves settlement, the market view and
 * studies, so the player is shown what is paid.
 *
 * <ul>
 *   <li>offered seats per class = Σ aircraft {@code seats(class) × departures};</li>
 *   <li>daily demand per class at the fare = weekly demand / 7, whole passengers (rounded down);</li>
 *   <li>carried per class = {@code min(daily demand, offered)}, shared by load factor: every aircraft
 *       on the route gets the same load factor;</li>
 *   <li>revenue = Σ classes {@code 2 × carried × fare} (both legs), whole by construction;</li>
 *   <li>costs = Σ aircraft (flight hours + departure fees) + handling of {@code 2 × Σ carried}
 *       passengers, rounded half down once ({@link CostModel#round}).</li>
 * </ul>
 * Round 9 ({@link DayEffects}, brief B3 and B4): weekly base demand per class becomes
 * {@code floor(base × (10,000 + bp) / 10,000)} before the fare curve; carried passengers bring
 * {@code extrasPerPassenger} each per leg ({@code floor} of the route's total); the exact costs are multiplied
 * by the spending level's {@code (10,000 + L) / 10,000} before the one rounding.
 * Round 11 (brief S-b): the costs then gain {@code passengers × servicesCostPerPassenger} (both legs) and never go
 * below 0 (floor), on the route and on each aircraft's share.
 * Round 13 (brief U-d): the weekly demand also loses the cargo demand penalty, before the fare curve.
 */
public final class RouteDayCalculator {

    private static final int SCALE = 6;

    private final DemandModel demand;
    private final CostModel costs;

    public RouteDayCalculator(DemandModel demand, CostModel costs) {
        this.demand = Preconditions.requireNonNull(demand, DemandModel.INVALID, "demand model is required");
        this.costs = Preconditions.requireNonNull(costs, CostModel.INVALID, "cost model is required");
    }

    public DemandModel demandModel() {
        return demand;
    }

    /** Per class: demand that day at the fare, seats offered each way, passengers carried each way. */
    public record ClassDay(long demand, long offered, long carried) {
    }

    /** One aircraft's share of the route's day, exact. */
    public record AircraftShare(AircraftId aircraftId, int departures, BigDecimal revenue, BigDecimal costs) {
    }

    /**
     * @param exactCosts costs before rounding; {@link #costs()} is the whole amount
     * @param passengers carried on both legs
     */
    public record RouteDay(PerClass<ClassDay> classes, long revenue, BigDecimal exactCosts, long passengers,
                           List<AircraftShare> aircraft) {

        public long costs() {
            return CostModel.round(exactCosts);
        }

        public long profit() {
            return revenue - costs();
        }

        public boolean flew() {
            return aircraft.stream().anyMatch(a -> a.departures() > 0);
        }
    }

    public RouteDay compute(MarketTerms terms, Fares fares, List<AircraftFlights> flights) {
        return compute(terms, fares, flights, DayEffects.NEUTRAL);
    }

    public RouteDay compute(MarketTerms terms, Fares fares, List<AircraftFlights> flights, DayEffects effects) {
        Preconditions.requireNonNull(effects, MarketTerms.INVALID, "effects are required");
        Preconditions.requireNonNull(terms, MarketTerms.INVALID, "terms are required");
        Preconditions.requireNonNull(fares, Fares.INVALID, "fares are required");
        Preconditions.requireNonNull(flights, FlownSegment.INVALID, "flights are required");
        PerClass<Long> unboosted = demand.baseWeeklyDemand(terms);
        PerClass<Long> base = PerClass.of(c -> effects.boostedWeeklyDemand(unboosted.get(c), c, terms.distanceKm()));
        Fares reference = demand.referenceFares(terms.distanceKm());
        PerClass<ClassDay> classes = PerClass.of(c -> {
            long offered = flights.stream().mapToLong(f -> f.offered(c)).sum();
            long daily = DemandModel.dailyDemandAt(base.get(c), reference.of(c), fares.of(c));
            return new ClassDay(daily, offered, Math.min(daily, offered));
        });
        long revenue = 0;
        long carriedEachWay = 0;
        for (SeatClass c : SeatClass.values()) {
            revenue += 2 * classes.get(c).carried() * fares.of(c);
            carriedEachWay += classes.get(c).carried();
        }
        long passengers = 2 * carriedEachWay;
        BigDecimal extras = effects.extrasPerPassenger();
        revenue += BigDecimal.valueOf(passengers).multiply(extras).setScale(0, RoundingMode.DOWN).longValueExact();
        BigDecimal multiplier = effects.costMultiplier();
        BigDecimal servicesPerPassenger = BigDecimal.valueOf(effects.servicesCostPerPassenger());

        BigDecimal total = costs.handling(BigDecimal.valueOf(passengers));
        List<AircraftShare> shares = new ArrayList<>();
        for (AircraftFlights f : flights) {
            BigDecimal flying = f.departures() == 0 ? BigDecimal.ZERO
                    : costs.aircraftCost(f.cabinUnits(), f.departures(), f.distanceKm(), f.cruiseKmh());
            total = total.add(flying);
            BigDecimal shareRevenue = BigDecimal.ZERO;
            BigDecimal shareCarried = BigDecimal.ZERO;
            for (SeatClass c : SeatClass.values()) {
                ClassDay day = classes.get(c);
                if (day.offered() == 0 || f.offered(c) == 0) {
                    continue;
                }
                // Same load factor for every aircraft: its seats' part of the class's carried passengers.
                BigDecimal carried = BigDecimal.valueOf(day.carried() * f.offered(c))
                        .divide(BigDecimal.valueOf(day.offered()), SCALE, RoundingMode.HALF_DOWN);
                shareCarried = shareCarried.add(carried);
                shareRevenue = shareRevenue.add(carried.multiply(BigDecimal.valueOf(2 * fares.of(c))));
            }
            shareRevenue = shareRevenue.add(shareCarried.multiply(BigDecimal.valueOf(2)).multiply(extras));
            BigDecimal sharePassengers = shareCarried.multiply(BigDecimal.valueOf(2));
            BigDecimal shareCosts = floorAtZero(flying.add(costs.handling(sharePassengers)).multiply(multiplier)
                    .add(sharePassengers.multiply(servicesPerPassenger)));
            shares.add(new AircraftShare(f.aircraftId(), f.departures(), shareRevenue, shareCosts));
        }
        BigDecimal routeCosts = floorAtZero(total.multiply(multiplier)
                .add(BigDecimal.valueOf(passengers).multiply(servicesPerPassenger)));
        return new RouteDay(classes, revenue, routeCosts, passengers, List.copyOf(shares));
    }

    private static BigDecimal floorAtZero(BigDecimal costs) {
        return costs.signum() < 0 ? BigDecimal.ZERO : costs;
    }
}
