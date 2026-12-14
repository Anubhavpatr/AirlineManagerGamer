package com.airlinemanager.fleet.application;

import com.airlinemanager.fleet.application.InMemoryFakes.FakeRunwayCategories;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryAircraftRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryGameClockRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelCatalogue;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryRouteReplica;
import com.airlinemanager.fleet.application.InMemoryFakes.MutableClock;
import com.airlinemanager.fleet.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftCommand;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.service.AircraftAssigner;
import com.airlinemanager.fleet.application.service.AssignAircraftService;
import com.airlinemanager.fleet.application.service.GetFleetService;
import com.airlinemanager.fleet.application.service.DeliveryService;
import com.airlinemanager.fleet.application.service.HandleWalletAnswerService;
import com.airlinemanager.fleet.application.service.OrderAircraftService;
import com.airlinemanager.fleet.application.service.ReplicateRoutesService;
import com.airlinemanager.fleet.application.service.RouteCategoryStore;
import com.airlinemanager.fleet.application.service.RouteResolver;
import com.airlinemanager.fleet.application.service.ScheduleAircraftService;
import com.airlinemanager.fleet.application.service.UnassignAircraftService;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.ScheduleOverlapException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.INSTANT_DELIVERY;
import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The schedule use case with in-memory fakes (ADR 0021). SMALL on LHR–CDG 350 km: 202-minute blocks. */
class ScheduleAircraftUseCaseTest {

    final InMemoryAircraftRepository aircraft = new InMemoryAircraftRepository();
    final InMemoryRouteReplica replica = new InMemoryRouteReplica();
    final FakeRunwayCategories runways = new FakeRunwayCategories().with("LHR", 9).with("CDG", 10);
    final InMemoryGameClockRepository clocks = new InMemoryGameClockRepository(CLOCK);
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final RouteResolver resolver = new RouteResolver(replica, runways, new RouteCategoryStore(replica));
    final AircraftAssigner assigner = new AircraftAssigner(aircraft, replica, clocks, events, clock);
    final ScheduleAircraftService schedule = new ScheduleAircraftService(aircraft, resolver, assigner);
    final AssignAircraftService assign = new AssignAircraftService(aircraft, resolver, assigner);
    final UnassignAircraftService unassign = new UnassignAircraftService(aircraft, clocks, events, clock);
    final GetFleetService fleet = new GetFleetService(aircraft, clocks, clock);
    final OrderAircraftService order = new OrderAircraftService(new InMemoryModelCatalogue(LONG, SMALL), aircraft,
            new InMemoryFakes.InMemoryModelUnlocks(), events, new Random(1), clock);
    /** Zero delivery time; the delivery job (DeliveryService) moves the paid aircraft into service (ADR 0020). */
    final HandleWalletAnswerService wallet = new HandleWalletAnswerService(aircraft,
            new InMemoryFakes.InMemoryAircraftOrderRepository(), inbox, events, clock,
            INSTANT_DELIVERY);
    final DeliveryService delivery = new DeliveryService(aircraft, events, clock);
    final ReplicateRoutesService replicate = new ReplicateRoutesService(replica, inbox);

    AircraftId deliveredSmall() {
        AircraftId id = order.order(new OrderAircraftCommand(PLAYER, SMALL.id(), new CabinLayout(30, 6, 0)))
                .aircraftId();
        wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(),
                aircraft.get(id).purchaseRequest().requestId(), PLAYER));
        delivery.deliverDueBatch(25);
        events.published.clear();
        aircraft.locks.clear();
        return id;
    }

    RouteId openRoute() {
        RouteId id = new RouteId(UUID.randomUUID());
        replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), id, PLAYER, new Iata("LHR"), new Iata("CDG"), 350));
        return id;
    }

    @Test
    void scheduleTakesTheAssignmentLocksAndSavesTheWeek() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute();

        AircraftView view = schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(5000, 0)));

        assertThat(view.assignment().routeId()).isEqualTo(route);
        assertThat(view.assignment().weeklyRotations()).isEqualTo(2);
        assertThat(view.departures()).containsExactly(0, 5000);
        assertThat(view.roundTripMinutes()).isEqualTo(202L);
        assertThat(view.utilisationBasisPoints()).isEqualTo(2 * 202 * 10_000L / 10_080);
        // Aircraft row first, then the replica's share lock: the same order as an assignment.
        assertThat(aircraft.locks).containsExactly("update:" + id);
        assertThat(replica.locks).contains("share:" + route);
        assertThat(aircraft.get(id).assignment().orElseThrow().departures()).containsExactly(0, 5000);
        assertThat(events.ofType(AircraftAssigned.class)).singleElement()
                .satisfies(e -> assertThat(e.departures()).containsExactly(0, 5000));
        assertThat(fleet.getAircraft(PLAYER, id).departures()).containsExactly(0, 5000);
    }

    @Test
    void rescheduleOnTheSameRoutePublishesUnassignedThenAssigned() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute();
        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(0)));
        events.published.clear();

        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(600, 3000)));

        assertThat(events.types()).containsExactly("AircraftUnassigned", "AircraftAssigned");
        assertThat(events.ofType(AircraftUnassigned.class).get(0).reason()).isEqualTo(UnassignReason.PLAYER);
        assertThat(events.ofType(AircraftAssigned.class).get(0).weeklyRotations()).isEqualTo(2);

        events.published.clear();
        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(3000, 600)));
        assertThat(events.published).as("the same week is no change").isEmpty();
    }

    @Test
    void theOldAssignmentStillWorksAndIsBackToBack() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute();

        AircraftView view = assign.assign(new AssignAircraftCommand(PLAYER, id, route, 3));

        assertThat(view.departures()).containsExactly(0, 202, 404);
        assertThat(events.ofType(AircraftAssigned.class)).singleElement().satisfies(e -> {
            assertThat(e.weeklyRotations()).isEqualTo(3);
            assertThat(e.departures()).containsExactly(0, 202, 404);
        });
        // A schedule after it may move the blocks; a later assignment by count resets them.
        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(100, 2000, 9000)));
        assertThat(assign.assign(new AssignAircraftCommand(PLAYER, id, route, 3)).departures())
                .containsExactly(0, 202, 404);
    }

    @Test
    void aRefusedScheduleLeavesTheWeekAndPublishesNothing() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute();
        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(0)));
        events.published.clear();

        assertThatThrownBy(() -> schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, route, List.of(0, 10_000))))
                .isInstanceOf(ScheduleOverlapException.class);

        assertThat(events.published).isEmpty();
        assertThat(aircraft.get(id).assignment().orElseThrow().departures()).containsExactly(0);
    }

    @Test
    void theAircraftAndRouteAreCheckedBeforeAnyLock() {
        RouteId route = openRoute();
        assertThatThrownBy(() -> schedule.schedule(new ScheduleAircraftCommand(PLAYER, AircraftId.newId(), route,
                List.of(0)))).isInstanceOf(AircraftNotFoundException.class);
        AircraftId id = deliveredSmall();
        assertThatThrownBy(() -> schedule.schedule(new ScheduleAircraftCommand(OTHER_PLAYER, id, route, List.of(0))))
                .isInstanceOf(AircraftNotFoundException.class);
        assertThatThrownBy(() -> schedule.schedule(new ScheduleAircraftCommand(PLAYER, id,
                new RouteId(UUID.randomUUID()), List.of(0)))).isInstanceOf(RouteNotActiveException.class);
        assertThat(aircraft.locks).isEmpty();
    }

    @Test
    void unassignEmptiesTheCalendar() {
        AircraftId id = deliveredSmall();
        schedule.schedule(new ScheduleAircraftCommand(PLAYER, id, openRoute(), List.of(0, 5000)));
        unassign.unassign(PLAYER, id);

        AircraftView view = fleet.getAircraft(PLAYER, id);
        assertThat(view.departures()).isEmpty();
        assertThat(view.roundTripMinutes()).isNull();
        assertThat(view.utilisationBasisPoints()).isZero();
    }
}
