package com.airlinemanager.operations.application.service;

import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.MarketTerms;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.SettlementCursor;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * Route markets from {@code network.RouteOpened} / {@code RouteClosed}. Game instants come from the
 * event's {@code occurredAt} and the cached game clock.
 *
 * <p>Lock order of {@link #routeOpened}: advisory xact lock {@code operations.route_market:<routeId>},
 * then the market row ({@code PESSIMISTIC_WRITE}), then advisory xact lock
 * {@code operations.cursor:<playerId>} for the player's first settlement cursor. {@link #routeClosed}
 * takes only the first two.
 */
public class ReplicateRoutesService implements ReplicateRoutesUseCase {

    private final RouteMarketRepository markets;
    private final SettlementCursors cursors;
    private final GameClockRepository clocks;
    private final ProcessedEvents processedEvents;
    private final DemandModel demand;

    public ReplicateRoutesService(RouteMarketRepository markets, SettlementCursors cursors, GameClockRepository clocks,
                                  ProcessedEvents processedEvents, DemandModel demand) {
        this.markets = markets;
        this.cursors = cursors;
        this.clocks = clocks;
        this.processedEvents = processedEvents;
        this.demand = demand;
    }

    @Override
    @Transactional
    public Outcome routeOpened(RouteOpenedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        markets.lockForReplication(f.routeId());
        Optional<RouteMarket> existing = markets.findByIdForUpdate(f.routeId());
        if (existing.isPresent()) {
            return Outcome.NO_CHANGE; // a repeat, or opened after a tombstone: ignored
        }
        RouteMarket market = RouteMarket.open(f.routeId(), f.playerId(), f.hubId(), f.from(), f.to(),
                new MarketTerms(f.distanceKm(), f.fromSize(), f.toSize()), demand, gameAt);
        markets.save(market);
        cursors.lockForCreation(f.playerId());
        if (cursors.find(f.playerId()).isEmpty()) {
            cursors.insert(SettlementCursor.start(f.playerId(), GameCalendar.dayOf(gameAt)));
        }
        return Outcome.OPENED;
    }

    @Override
    @Transactional
    public Outcome routeClosed(RouteClosedFact f) {
        if (!processedEvents.markProcessed(f.eventId())) {
            return Outcome.DUPLICATE_EVENT;
        }
        Instant gameAt = clocks.current().gameTimeAt(f.occurredAt());
        markets.lockForReplication(f.routeId());
        Optional<RouteMarket> existing = markets.findByIdForUpdate(f.routeId());
        if (existing.isEmpty()) {
            markets.save(RouteMarket.tombstone(f.routeId(), f.playerId(), gameAt));
            return Outcome.TOMBSTONE;
        }
        RouteMarket market = existing.get();
        if (!market.close(gameAt)) {
            return Outcome.NO_CHANGE;
        }
        markets.save(market);
        return Outcome.CLOSED;
    }
}
