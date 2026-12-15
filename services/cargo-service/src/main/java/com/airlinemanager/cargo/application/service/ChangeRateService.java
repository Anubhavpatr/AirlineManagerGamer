package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.CargoRouteView;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.domain.exception.CargoRouteNotFoundException;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import com.airlinemanager.cargo.domain.model.GameCalendar;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.domaincore.InvariantViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Changes a route's cargo rate from the next game day. One lock: the route's row ({@code PESSIMISTIC_WRITE}). Until
 * research has opened cargo every request is refused, whatever it asks for.
 */
public class ChangeRateService implements ChangeRateUseCase {

    private final CargoMarketRepository markets;
    private final FreighterSegments segments;
    private final CargoUnlockRepository unlocks;
    private final GameClockRepository clocks;
    private final Clock clock;

    public ChangeRateService(CargoMarketRepository markets, FreighterSegments segments,
                             CargoUnlockRepository unlocks, GameClockRepository clocks, Clock clock) {
        this.markets = markets;
        this.segments = segments;
        this.unlocks = unlocks;
        this.clocks = clocks;
        this.clock = clock;
    }

    @Override
    @Transactional
    public CargoRouteView changeRate(PlayerId playerId, String routeId, Long rate) {
        unlocks.findByPlayer(playerId).requireCargo();
        CargoMarket market = parse(routeId).flatMap(markets::findByIdForUpdate)
                .filter(m -> m.isOwnedBy(playerId) && m.isOpen())
                .orElseThrow(() -> new CargoRouteNotFoundException(routeId));
        Instant gameNow = clocks.current().gameTimeAt(clock.instant());
        if (market.changeRate(rate, CargoMarket.RATE_COOLDOWN, gameNow)) {
            markets.save(market);
        }
        return CargoRouteView.of(market, segments.findOpenByRoute(market.routeId()), GameCalendar.dayOf(gameNow),
                gameNow);
    }

    private static Optional<RouteId> parse(String routeId) {
        try {
            return Optional.of(RouteId.of(routeId));
        } catch (InvariantViolationException e) {
            return Optional.empty();
        }
    }
}
