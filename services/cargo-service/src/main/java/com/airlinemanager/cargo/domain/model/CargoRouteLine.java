package com.airlinemanager.cargo.domain.model;

import java.time.LocalDate;
import java.util.List;

/**
 * One route's cargo on one game day (round 13 brief C-b).
 *
 * @param tonnes both legs together
 */
public record CargoRouteLine(long tonnes, long revenue, long flightCosts, long serviceCost) {

    /** @param segments the player's freighter segments on this route that touch {@code day} */
    public static CargoRouteLine of(CargoMarket market, LocalDate day, List<FreighterSegment> segments,
                                    CargoSettings settings) {
        CargoTerms terms = market.terms();
        long rate = market.rateOn(day).orElseThrow(() -> new IllegalArgumentException("A tombstone has no rate"));
        long capacity = 0;
        long flightCosts = 0;
        for (FreighterSegment s : segments) {
            int departures = s.departuresOn(day);
            capacity += (long) s.cargoTonnes() * departures;
            flightCosts += departures * terms.flightCost(s.cargoTonnes());
        }
        long demand = terms.demandCaptured(rate, settings.points(CargoCharacteristic.COVERAGE));
        long tonnes = 2 * Math.min(demand, capacity);
        return new CargoRouteLine(tonnes,
                CargoTerms.revenue(tonnes, rate, settings.points(CargoCharacteristic.TRANSIT)), flightCosts,
                tonnes * settings.costPerTonne());
    }
}
