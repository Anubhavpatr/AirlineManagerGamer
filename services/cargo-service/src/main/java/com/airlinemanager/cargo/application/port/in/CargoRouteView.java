package com.airlinemanager.cargo.application.port.in;

import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.FreighterSegment;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.RouteId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One open route's cargo market on one game day.
 *
 * @param demandPerDay     tonnes per direction at the reference rate
 * @param nextRate         the rate from the next game day, {@code null} when none is set
 * @param rateChangeableAt game instant, {@code null} when the rate can change now
 * @param capacityPerDay   tonnes per direction the assigned freighters offer on the day's weekday
 */
public record CargoRouteView(RouteId routeId, Iata from, Iata to, long distanceKm, long demandPerDay,
                             long referenceRate, long rate, Long nextRate, Instant rateChangeableAt,
                             long capacityPerDay, int freighters) {

    /** @param segments the open freighter segments of this route */
    public static CargoRouteView of(CargoMarket market, List<FreighterSegment> segments, LocalDate today,
                                    Instant gameNow) {
        CargoTerms terms = market.terms();
        return new CargoRouteView(market.routeId(), market.from(), market.to(), terms.distanceKm(),
                terms.demandPerDay(), terms.referenceRate(), market.rateOn(today).orElseThrow(),
                market.nextRateAfter(today).orElse(null),
                market.rateChangeableAt(CargoMarket.RATE_COOLDOWN, gameNow).orElse(null),
                segments.stream().mapToLong(s -> s.weekdayCapacity(today)).sum(), segments.size());
    }
}
