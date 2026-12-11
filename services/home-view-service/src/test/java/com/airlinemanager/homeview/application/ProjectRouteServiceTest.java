package com.airlinemanager.homeview.application;

import com.airlinemanager.homeview.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.homeview.application.port.in.ProjectionOutcome;
import com.airlinemanager.homeview.application.port.in.RouteClosedFact;
import com.airlinemanager.homeview.application.port.in.RouteOpenedFact;
import com.airlinemanager.homeview.application.service.GetHomeRoutesService;
import com.airlinemanager.homeview.application.service.ProjectRouteService;
import com.airlinemanager.homeview.domain.model.Coordinates;
import com.airlinemanager.homeview.domain.model.HomeRoute;
import com.airlinemanager.homeview.domain.model.Iata;
import com.airlinemanager.homeview.domain.model.PlayerId;
import com.airlinemanager.homeview.domain.model.RouteId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** RouteOpened / RouteClosed → the player's routes on Home: open, close, replay, out of order, duplicates. */
class ProjectRouteServiceTest {

    static final Instant T0 = Instant.parse("2026-12-11T04:14:51Z");

    final InMemoryHomeRouteRepository repository = new InMemoryHomeRouteRepository();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final ProjectRouteService project = new ProjectRouteService(repository, inbox);
    final GetHomeRoutesService query = new GetHomeRoutesService(repository);
    final PlayerId player = new PlayerId(UUID.randomUUID());

    HomeRoute route(String from, String to) {
        return new HomeRoute(new RouteId(UUID.randomUUID()), player, new Iata(from), new Iata(to),
                new Coordinates(25.2532, 55.3657), new Coordinates(51.47, -0.4543));
    }

    RouteOpenedFact opened(HomeRoute route, Instant at) {
        return new RouteOpenedFact(UUID.randomUUID(), at, route);
    }

    RouteClosedFact closed(HomeRoute route, Instant at) {
        return new RouteClosedFact(UUID.randomUUID(), at, route.id(), route.playerId());
    }

    @Test
    void anOpenedRouteIsShownToItsPlayerOnly() {
        HomeRoute dxbLhr = route("DXB", "LHR");

        assertThat(project.routeOpened(opened(dxbLhr, T0))).isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(query.getRoutes(player)).containsExactly(dxbLhr);
        assertThat(query.getRoutes(new PlayerId(UUID.randomUUID()))).isEmpty();
        assertThat(repository.locks).containsExactly(dxbLhr.id());
    }

    @Test
    void routesAreOrderedByOriginAndDestination() {
        HomeRoute lhrJfk = route("LHR", "JFK");
        HomeRoute dxbSin = route("DXB", "SIN");
        HomeRoute dxbLhr = route("DXB", "LHR");
        project.routeOpened(opened(lhrJfk, T0));
        project.routeOpened(opened(dxbSin, T0));
        project.routeOpened(opened(dxbLhr, T0));

        assertThat(query.getRoutes(player)).containsExactly(dxbLhr, dxbSin, lhrJfk);
    }

    @Test
    void aClosedRouteIsRemoved() {
        HomeRoute dxbLhr = route("DXB", "LHR");
        HomeRoute dxbSin = route("DXB", "SIN");
        project.routeOpened(opened(dxbLhr, T0));
        project.routeOpened(opened(dxbSin, T0));

        assertThat(project.routeClosed(closed(dxbLhr, T0.plusSeconds(60)))).isEqualTo(ProjectionOutcome.APPLIED);

        assertThat(query.getRoutes(player)).containsExactly(dxbSin);
    }

    @Test
    void aCloseBeforeItsOpenDoesNotLeaveTheRouteBehind() {
        HomeRoute dxbLhr = route("DXB", "LHR");

        assertThat(project.routeClosed(closed(dxbLhr, T0.plusSeconds(60)))).isEqualTo(ProjectionOutcome.APPLIED);
        assertThat(project.routeOpened(opened(dxbLhr, T0))).isEqualTo(ProjectionOutcome.STALE_EVENT);

        assertThat(query.getRoutes(player)).isEmpty();
    }

    @Test
    void aReplayedOpenAfterTheCloseIsIgnored() {
        HomeRoute dxbLhr = route("DXB", "LHR");
        RouteOpenedFact open = opened(dxbLhr, T0);
        project.routeOpened(open);
        project.routeClosed(closed(dxbLhr, T0.plusSeconds(60)));

        // Same event, new event id (e.g. a republish): the inbox does not catch it, the tombstone does.
        assertThat(project.routeOpened(new RouteOpenedFact(UUID.randomUUID(), open.occurredAt(), dxbLhr)))
                .isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(query.getRoutes(player)).isEmpty();
    }

    @Test
    void anOlderOpenReplayedLaterIsStale() {
        HomeRoute dxbLhr = route("DXB", "LHR");
        HomeRoute corrected = new HomeRoute(dxbLhr.id(), player, new Iata("DXB"), new Iata("LHR"),
                new Coordinates(25.25, 55.36), new Coordinates(51.47, -0.45));
        project.routeOpened(opened(corrected, T0.plusSeconds(10)));

        assertThat(project.routeOpened(opened(dxbLhr, T0))).isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(query.getRoutes(player)).containsExactly(corrected);
        assertThat(repository.saves).isEqualTo(1);
    }

    @Test
    void duplicateDeliveryIsDroppedBeforeTheLock() {
        HomeRoute dxbLhr = route("DXB", "LHR");
        RouteOpenedFact open = opened(dxbLhr, T0);
        RouteClosedFact close = closed(dxbLhr, T0.plusSeconds(60));
        project.routeOpened(open);
        project.routeClosed(close);

        assertThat(project.routeOpened(open)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(project.routeClosed(close)).isEqualTo(ProjectionOutcome.DUPLICATE_EVENT);
        assertThat(repository.locks).hasSize(2);
        assertThat(repository.saves).isEqualTo(2);
        assertThat(query.getRoutes(player)).isEmpty();
    }

    @Test
    void aSecondCloseIsIgnored() {
        HomeRoute dxbLhr = route("DXB", "LHR");
        project.routeOpened(opened(dxbLhr, T0));
        project.routeClosed(closed(dxbLhr, T0.plusSeconds(60)));

        assertThat(project.routeClosed(closed(dxbLhr, T0.plusSeconds(120)))).isEqualTo(ProjectionOutcome.STALE_EVENT);
        assertThat(repository.routes.get(dxbLhr.id()).eventAt()).contains(T0.plusSeconds(60));
    }

    @Test
    void aPlayerWithoutRoutesGetsAnEmptyList() {
        assertThat(query.getRoutes(player)).isEmpty();
    }
}
