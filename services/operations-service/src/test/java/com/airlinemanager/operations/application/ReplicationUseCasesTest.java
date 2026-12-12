package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.operations.application.port.in.GameWorldStartedFact;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;
import com.airlinemanager.operations.domain.model.FlownSegment;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStatus;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.Seats;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.FROM;
import static com.airlinemanager.operations.domain.Fixtures.HUB;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TO;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;

class ReplicationUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();

    private RouteOpenedFact opened(UUID eventId) {
        return new RouteOpenedFact(eventId, h.clock.instant(), ROUTE, PLAYER, HUB, FROM, TO, 1000, new MarketSize(10),
                new MarketSize(10));
    }

    @Test
    void anOpenedRouteGetsAMarketAtReferenceFaresAndThePlayerACursor() {
        assertThat(h.replicateRoutes.routeOpened(opened(UUID.randomUUID()))).isEqualTo(ReplicateRoutesUseCase.Outcome.OPENED);

        RouteMarket market = h.markets.byId.get(ROUTE);
        assertThat(market.openedAtGame()).isEqualTo(Instant.parse("2026-12-14T10:00:00Z"));
        assertThat(market.fares().economy()).isEqualTo(130);
        assertThat(h.cursors.byPlayer.get(PLAYER).lastSettledGameDay()).isEqualTo(MONDAY.minusDays(1));
    }

    @Test
    void aRepeatedEventOrASecondOpeningChangesNothing() {
        UUID eventId = UUID.randomUUID();
        h.replicateRoutes.routeOpened(opened(eventId));
        assertThat(h.replicateRoutes.routeOpened(opened(eventId))).isEqualTo(ReplicateRoutesUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.replicateRoutes.routeOpened(opened(UUID.randomUUID()))).isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
    }

    @Test
    void aSecondRouteKeepsTheFirstCursor() {
        h.openRoute(ROUTE, PLAYER);
        h.advance(Duration.ofDays(2));
        h.openRoute(OTHER_ROUTE, PLAYER);
        assertThat(h.cursors.byPlayer.get(PLAYER).lastSettledGameDay()).isEqualTo(MONDAY.minusDays(1));
    }

    @Test
    void closingARouteKeepsItsMarketClosed() {
        h.openRoute(ROUTE, PLAYER);
        RouteClosedFact closed = new RouteClosedFact(UUID.randomUUID(), h.clock.instant(), ROUTE, PLAYER);
        assertThat(h.replicateRoutes.routeClosed(closed)).isEqualTo(ReplicateRoutesUseCase.Outcome.CLOSED);
        assertThat(h.markets.byId.get(ROUTE).status()).isEqualTo(MarketStatus.CLOSED);
        assertThat(h.replicateRoutes.routeClosed(new RouteClosedFact(UUID.randomUUID(), h.clock.instant(), ROUTE,
                PLAYER))).isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
    }

    @Test
    void aCloseSeenBeforeTheOpeningLeavesATombstoneThatWins() {
        assertThat(h.replicateRoutes.routeClosed(new RouteClosedFact(UUID.randomUUID(), h.clock.instant(), ROUTE,
                PLAYER))).isEqualTo(ReplicateRoutesUseCase.Outcome.TOMBSTONE);
        assertThat(h.replicateRoutes.routeOpened(opened(UUID.randomUUID()))).isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
        assertThat(h.markets.byId.get(ROUTE).isTombstone()).isTrue();
        assertThat(h.cursors.byPlayer).isEmpty();
    }

    @Test
    void anAssignmentOpensASegmentAndAReassignmentClosesThePreviousOne() {
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
        Instant firstAt = h.gameNow();
        h.advance(Duration.ofHours(5));
        AircraftAssignedFact again = new AircraftAssignedFact(UUID.randomUUID(), h.clock.instant(), AIRCRAFT, PLAYER,
                OTHER_ROUTE, new AircraftAssignedFact.Supply(new Seats(90, 5, 0), 100, 800, 1200, TWICE_A_WEEK));

        assertThat(h.replicateAircraft.aircraftAssigned(again)).isEqualTo(ReplicateFlownAircraftUseCase.Outcome.REOPENED);

        assertThat(h.replica.of(AIRCRAFT)).hasSize(2);
        FlownSegment first = h.replica.of(AIRCRAFT).get(0);
        assertThat(first.fromGame()).isEqualTo(firstAt);
        assertThat(first.toGame()).isEqualTo(h.gameNow());
        assertThat(h.replica.findOpenForUpdate(AIRCRAFT)).get()
                .satisfies(s -> assertThat(s.routeId()).isEqualTo(OTHER_ROUTE));
    }

    @Test
    void anAssignmentWithoutSupplyOpensNothingButStillClosesThePreviousSegment() {
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
        AircraftAssignedFact incomplete = new AircraftAssignedFact(UUID.randomUUID(), h.clock.instant(), AIRCRAFT,
                PLAYER, OTHER_ROUTE, null);

        assertThat(h.replicateAircraft.aircraftAssigned(incomplete))
                .isEqualTo(ReplicateFlownAircraftUseCase.Outcome.SKIPPED_INCOMPLETE);
        assertThat(h.replica.findOpenForUpdate(AIRCRAFT)).isEmpty();
    }

    @Test
    void anUnassignmentClosesTheOpenSegment() {
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
        h.unassign(AIRCRAFT, PLAYER, ROUTE);
        assertThat(h.replica.findOpenForUpdate(AIRCRAFT)).isEmpty();
        assertThat(h.replicateAircraft.aircraftUnassigned(new com.airlinemanager.operations.application.port.in
                .AircraftUnassignedFact(UUID.randomUUID(), h.clock.instant(), AIRCRAFT, PLAYER, ROUTE)))
                .isEqualTo(ReplicateFlownAircraftUseCase.Outcome.NOTHING_OPEN);
    }

    @Test
    void theGameClockKeepsTheNewestSettings() {
        Instant occurred = OperationsHarness.REAL_START.plusSeconds(60);
        GameWorldStartedFact newer = new GameWorldStartedFact(UUID.randomUUID(), occurred, Instant.parse("2031-01-01T00:00:00Z"),
                occurred, 60);
        assertThat(h.cacheClock.gameWorldStarted(newer)).isEqualTo(CacheGameClockUseCase.Outcome.APPLIED);
        assertThat(h.cacheClock.gameWorldStarted(newer)).isEqualTo(CacheGameClockUseCase.Outcome.DUPLICATE_EVENT);
        GameWorldStartedFact older = new GameWorldStartedFact(UUID.randomUUID(), occurred.minusSeconds(30),
                Instant.parse("2032-01-01T00:00:00Z"), occurred, 1);
        assertThat(h.cacheClock.gameWorldStarted(older)).isEqualTo(CacheGameClockUseCase.Outcome.STALE_EVENT);
        assertThat(h.clocks.clock.speed()).isEqualTo(60);
    }
}
