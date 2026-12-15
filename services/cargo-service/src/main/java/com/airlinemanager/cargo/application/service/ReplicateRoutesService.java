package com.airlinemanager.cargo.application.service;

import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.RouteClosedFact;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.domain.model.CargoMarket;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Cargo markets from {@code network.RouteOpened} / {@code RouteClosed}. One lock: the route's row, by the insert
 * ({@code ON CONFLICT DO NOTHING}) or {@code PESSIMISTIC_WRITE}. The first rate applies from the game day of the
 * event.
 */
public class ReplicateRoutesService implements ReplicateRoutesUseCase {

    private final CargoMarketRepository markets;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;

    public ReplicateRoutesService(CargoMarketRepository markets, GameClockRepository clocks,
                                  ProcessedEvents processedEvents) {
        this.markets = markets;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
    }

    @Override
    @Transactional
    public Outcome routeOpened(RouteOpenedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        return markets.insertIfAbsent(CargoMarket.open(f.routeId(), f.playerId(), f.from(), f.to(), f.terms(), gameAt))
                ? Outcome.OPENED : Outcome.NO_CHANGE;
    }

    @Override
    @Transactional
    public Outcome routeClosed(RouteClosedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        if (markets.insertIfAbsent(CargoMarket.tombstone(f.routeId(), f.playerId()))) {
            return Outcome.TOMBSTONE;
        }
        CargoMarket market = markets.findByIdForUpdate(f.routeId())
                .orElseThrow(() -> new IllegalStateException("No cargo_route " + f.routeId()));
        if (!market.close()) {
            return Outcome.NO_CHANGE;
        }
        markets.save(market);
        return Outcome.CLOSED;
    }
}
