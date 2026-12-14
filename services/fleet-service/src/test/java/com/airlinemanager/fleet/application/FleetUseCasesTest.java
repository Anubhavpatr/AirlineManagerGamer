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
import com.airlinemanager.fleet.application.port.in.DeliveryBatch;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.fleet.application.port.in.GameWorldStartedFact;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.fleet.application.port.in.ModelView;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.OverdueBatch;
import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RouteClosedFact;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.service.AircraftAssigner;
import com.airlinemanager.fleet.application.service.AssignAircraftService;
import com.airlinemanager.fleet.application.service.CacheGameClockService;
import com.airlinemanager.fleet.application.service.ClosedRouteUnassigner;
import com.airlinemanager.fleet.application.service.ConfigureCabinService;
import com.airlinemanager.fleet.application.service.GetFleetService;
import com.airlinemanager.fleet.application.service.GetModelsService;
import com.airlinemanager.fleet.application.service.DeliveryService;
import com.airlinemanager.fleet.application.service.HandleWalletAnswerService;
import com.airlinemanager.fleet.application.service.OrderAircraftService;
import com.airlinemanager.fleet.application.service.PaymentTimeoutService;
import com.airlinemanager.fleet.application.service.ReplicateRoutesService;
import com.airlinemanager.fleet.application.service.RequestCheckService;
import com.airlinemanager.fleet.application.service.RouteCategoryStore;
import com.airlinemanager.fleet.application.service.RouteResolver;
import com.airlinemanager.fleet.application.service.UnassignAircraftFromClosedRouteService;
import com.airlinemanager.fleet.application.service.UnassignAircraftService;
import com.airlinemanager.fleet.application.service.WornOutService;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckCompleted;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRequested;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AirportsUnavailableException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RouteId;
import com.airlinemanager.fleet.domain.model.RouteStatus;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.INSTANT_DELIVERY;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FleetUseCasesTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);

    final InMemoryAircraftRepository aircraft = new InMemoryAircraftRepository();
    final InMemoryModelCatalogue catalogue = new InMemoryModelCatalogue(LONG, SMALL);
    final InMemoryRouteReplica replica = new InMemoryRouteReplica();
    final FakeRunwayCategories runways = new FakeRunwayCategories().with("LHR", 9).with("CDG", 10).with("DXB", 10)
            .with("XSS", 2);
    final InMemoryGameClockRepository clocks = new InMemoryGameClockRepository(CLOCK);
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final RouteResolver resolver = new RouteResolver(replica, runways, new RouteCategoryStore(replica));
    final OrderAircraftService order = new OrderAircraftService(catalogue, aircraft, new InMemoryFakes.InMemoryModelUnlocks(), events, new Random(1), clock);
    final GetFleetService fleet = new GetFleetService(aircraft, clocks, clock);
    final GetModelsService models = new GetModelsService(catalogue, resolver, new InMemoryFakes.InMemoryModelUnlocks());
    /** Zero delivery time here: the delivery job (DeliveryService) is what moves the aircraft into service. */
    final HandleWalletAnswerService wallet = new HandleWalletAnswerService(aircraft,
            new InMemoryFakes.InMemoryAircraftOrderRepository(), inbox, events, clock,
            INSTANT_DELIVERY);
    final DeliveryService delivery = new DeliveryService(aircraft, events, clock);
    final PaymentTimeoutService timeout = new PaymentTimeoutService(aircraft,
            new InMemoryFakes.InMemoryAircraftOrderRepository(), events, clock, TIMEOUT);
    final AssignAircraftService assign = new AssignAircraftService(aircraft, resolver,
            new AircraftAssigner(aircraft, replica, clocks, events, clock));
    final UnassignAircraftService unassign = new UnassignAircraftService(aircraft, clocks, events, clock);
    final ConfigureCabinService cabin = new ConfigureCabinService(aircraft, clocks, events, clock);
    final RequestCheckService checks = new RequestCheckService(aircraft, catalogue, clocks, events, clock);
    final ReplicateRoutesService replicate = new ReplicateRoutesService(replica, inbox);
    final UnassignAircraftFromClosedRouteService closedRoute = new UnassignAircraftFromClosedRouteService(aircraft,
            new ClosedRouteUnassigner(aircraft, clocks, events, clock));
    final WornOutService wornOut = new WornOutService(aircraft, clocks, events, clock);
    final CacheGameClockService gameClock = new CacheGameClockService(clocks, inbox);

    // --- helpers ---------------------------------------------------------------------------------

    AircraftView orderSmall() {
        return order.order(new OrderAircraftCommand(PLAYER, SMALL.id(), new CabinLayout(30, 6, 0)));
    }

    RequestId purchaseRequest(AircraftId id) {
        return aircraft.get(id).purchaseRequest().requestId();
    }

    AircraftId deliveredSmall() {
        AircraftId id = orderSmall().aircraftId();
        wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchaseRequest(id), PLAYER));
        delivery.deliverDueBatch(25);
        events.published.clear();
        return id;
    }

    RouteId openRoute(String from, String to, long distanceKm) {
        RouteId id = new RouteId(UUID.randomUUID());
        replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), id, PLAYER, new Iata(from), new Iata(to), distanceKm));
        return id;
    }

    // --- purchase saga ---------------------------------------------------------------------------

    @Test
    void orderSavesAPendingAircraftAndAsksTheWallet() {
        AircraftView view = orderSmall();

        assertThat(view.status()).isEqualTo(AircraftStatus.PENDING_PAYMENT);
        assertThat(view.price()).isEqualTo(1_200_000);
        assertThat(view.registration()).matches("AM-[A-Z0-9]{4}");
        assertThat(aircraft.size()).isEqualTo(1);
        assertThat(aircraft.locks).containsExactly("registrations:" + PLAYER);
        assertThat(events.types()).containsExactly("AircraftOrdered", "AircraftPaymentRequested");
        assertThat(events.ofType(AircraftOrdered.class).get(0).requestId())
                .isEqualTo(events.ofType(AircraftPaymentRequested.class).get(0).requestId());
    }

    @Test
    void registrationsAreUniquePerPlayer() {
        for (int i = 0; i < 20; i++) {
            orderSmall();
        }
        assertThat(fleet.listAircraft(PLAYER)).extracting(AircraftView::registration).doesNotHaveDuplicates();
    }

    @Test
    void unknownModelOrBadCabinOrdersNothing() {
        assertThatThrownBy(() -> order.order(new OrderAircraftCommand(PLAYER, new AircraftModelId("ZZ-99"),
                new CabinLayout(1, 0, 0)))).isInstanceOf(ModelNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.model_not_found");
        assertThatThrownBy(() -> order.order(new OrderAircraftCommand(PLAYER, SMALL.id(), new CabinLayout(49, 0, 0))))
                .isInstanceOf(InvalidCabinException.class);
        assertThat(aircraft.size()).isZero();
        assertThat(aircraft.locks).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void debitSchedulesTheDeliveryAndDuplicatesChangeNothing() {
        AircraftId id = orderSmall().aircraftId();
        UUID eventId = UUID.randomUUID();
        WalletAnswerCommand debited = WalletAnswerCommand.debited(eventId, purchaseRequest(id), PLAYER);

        assertThat(wallet.handle(debited)).isEqualTo(Outcome.DELIVERY_SCHEDULED);
        assertThat(wallet.handle(debited)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchaseRequest(id), PLAYER)))
                .isEqualTo(Outcome.NO_CHANGE);
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.IN_DELIVERY);
        assertThat(events.types()).containsExactly("AircraftOrdered", "AircraftPaymentRequested",
                "AircraftDeliveryScheduled");

        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(1, 1));
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.IN_SERVICE);
        assertThat(fleet.getAircraft(PLAYER, id).deliveryDueAt()).isNull();
        assertThat(fleet.getAircraft(PLAYER, id).deliveredAt()).isEqualTo(T0);
        assertThat(events.ofType(AircraftDelivered.class)).hasSize(1);
        assertThat(aircraft.locks).contains("request:" + purchaseRequest(id));
    }

    @Test
    void rejectionCancelsTheOrder() {
        AircraftId id = orderSmall().aircraftId();

        assertThat(wallet.handle(WalletAnswerCommand.rejected(UUID.randomUUID(), purchaseRequest(id), PLAYER,
                new CancelReason("wallet.insufficient_funds")))).isEqualTo(Outcome.ORDER_CANCELLED);

        AircraftView view = fleet.getAircraft(PLAYER, id);
        assertThat(view.status()).isEqualTo(AircraftStatus.CANCELLED);
        assertThat(view.cancelReason()).isEqualTo("wallet.insufficient_funds");
        assertThat(events.ofType(AircraftOrderCancelled.class)).hasSize(1);
    }

    @Test
    void foreignAnswersAreIgnored() {
        AircraftId id = orderSmall().aircraftId();
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), RequestId.newId(), PLAYER)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchaseRequest(id), OTHER_PLAYER)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.PENDING_PAYMENT);
    }

    @Test
    void timeoutCancelsAndALateDebitIsRefunded() {
        AircraftId id = orderSmall().aircraftId();
        assertThat(timeout.overduePayments()).isEmpty();

        clock.advance(TIMEOUT);
        assertThat(timeout.overduePayments()).containsExactly(id);
        assertThat(timeout.expireIfOverdue(id)).isTrue();
        assertThat(timeout.expireIfOverdue(id)).isFalse();
        assertThat(timeout.overduePayments()).isEmpty();
        assertThat(fleet.getAircraft(PLAYER, id).cancelReason()).isEqualTo("fleet.payment_timeout");

        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchaseRequest(id), PLAYER)))
                .isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchaseRequest(id), PLAYER)))
                .isEqualTo(Outcome.NO_CHANGE);
        List<AircraftRefundRequested> refunds = events.ofType(AircraftRefundRequested.class);
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0).amount().amount()).isEqualTo(1_200_000);
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.CANCELLED);
    }

    @Test
    void anotherPlayersAircraftIsNotFound() {
        AircraftId id = deliveredSmall();
        assertThatThrownBy(() -> fleet.getAircraft(OTHER_PLAYER, id)).isInstanceOf(AircraftNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.aircraft_not_found");
        assertThatThrownBy(() -> unassign.unassign(OTHER_PLAYER, id)).isInstanceOf(AircraftNotFoundException.class);
        assertThatThrownBy(() -> checks.requestCheck(OTHER_PLAYER, id, CheckType.A))
                .isInstanceOf(AircraftNotFoundException.class);
        assertThat(fleet.listAircraft(OTHER_PLAYER)).isEmpty();
    }

    // --- catalogue and assignment ------------------------------------------------------------------

    @Test
    void catalogueWithoutRouteHasNoFitInformation() {
        List<ModelView> all = models.listModels(PLAYER);
        assertThat(all).extracting(m -> m.model().id()).containsExactly(SMALL.id(), LONG.id()); // cheapest first
        assertThat(all).allSatisfy(m -> {
            assertThat(m.fits()).isNull();
            assertThat(m.maxWeeklyRotations()).isNull();
        });
    }

    @Test
    void catalogueForARouteResolvesRunwayCategoriesOnceAndStoresThem() {
        RouteId route = openRoute("DXB", "LHR", 5470);

        List<ModelView> fit = models.listModelsFor(PLAYER, route);

        assertThat(fit).extracting(ModelView::fits).containsExactly(false, true); // SMALL out of range, LONG fits
        // LONG: 5,470 km at 860 km/h → legs of 382 min, round trip 884 min → 11 a week
        assertThat(fit.get(1).maxWeeklyRotations()).isEqualTo(11);
        assertThat(runways.lookups).containsExactly(new Iata("DXB"), new Iata("LHR"));
        assertThat(replica.routes.get(route).fromCategory()).isEqualTo(new RunwayCategory(10));
        assertThat(replica.routes.get(route).toCategory()).isEqualTo(new RunwayCategory(9));

        models.listModelsFor(PLAYER, route);
        assertThat(runways.lookups).hasSize(2); // stored on the replica row
    }

    @Test
    void catalogueForAnUnusableRouteFails() {
        RouteId route = openRoute("DXB", "LHR", 5470);
        assertThatThrownBy(() -> models.listModelsFor(OTHER_PLAYER, route)).isInstanceOf(RouteNotActiveException.class);
        assertThatThrownBy(() -> models.listModelsFor(PLAYER, new RouteId(UUID.randomUUID())))
                .isInstanceOf(RouteNotActiveException.class);
        runways.unavailable = true;
        assertThatThrownBy(() -> models.listModelsFor(PLAYER, route)).isInstanceOf(AirportsUnavailableException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.airports_unavailable");
        runways.unavailable = false;
        RouteId unknownAirport = openRoute("DXB", "QQQ", 100);
        assertThatThrownBy(() -> models.listModelsFor(PLAYER, unknownAirport))
                .isInstanceOf(AirportsUnavailableException.class);
    }

    @Test
    void assignLocksTheAircraftThenSharesTheRoute() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute("LHR", "CDG", 350);

        AircraftView view = assign.assign(new AssignAircraftCommand(PLAYER, id, route, 49));

        assertThat(view.assignment().routeId()).isEqualTo(route);
        assertThat(view.assignment().weeklyRotations()).isEqualTo(49);
        assertThat(events.ofType(AircraftAssigned.class)).hasSize(1);
        assertThat(aircraft.locks).contains("update:" + id);
        assertThat(replica.locks).contains("share:" + route);
        assertThatThrownBy(() -> cabin.configureCabin(PLAYER, id, new CabinLayout(40, 0, 0)))
                .isInstanceOf(AircraftAssignedException.class);
    }

    @Test
    void shortHaulCannotFlyDubaiToLondon() {
        AircraftId id = deliveredSmall();
        RouteId route = openRoute("DXB", "LHR", 5470);
        assertThatThrownBy(() -> assign.assign(new AssignAircraftCommand(PLAYER, id, route, 1)))
                .isInstanceOf(OutOfRangeException.class).hasFieldOrPropertyWithValue("code", "fleet.out_of_range");
        assertThat(events.published).isEmpty();
    }

    @Test
    void assignChecksTheAircraftBeforeTheRoute() {
        RouteId route = openRoute("LHR", "CDG", 350);
        assertThatThrownBy(() -> assign.assign(new AssignAircraftCommand(PLAYER, AircraftId.newId(), route, 1)))
                .isInstanceOf(AircraftNotFoundException.class);
        assertThat(runways.lookups).isEmpty();
    }

    @Test
    void unassignIsQuietWhenNothingIsAssigned() {
        AircraftId id = deliveredSmall();
        unassign.unassign(PLAYER, id);
        assertThat(events.published).isEmpty();

        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 3));
        unassign.unassign(PLAYER, id);
        assertThat(events.ofType(AircraftUnassigned.class)).singleElement()
                .satisfies(e -> assertThat(e.reason()).isEqualTo(UnassignReason.PLAYER));
        assertThat(fleet.getAircraft(PLAYER, id).assignment()).isNull();
    }

    @Test
    void cabinCanBeReconfiguredWhileUnassigned() {
        AircraftId id = deliveredSmall();
        AircraftView view = cabin.configureCabin(PLAYER, id, new CabinLayout(48, 0, 0));
        assertThat(view.cabin()).isEqualTo(new CabinLayout(48, 0, 0));
        assertThat(aircraft.get(id).cabin()).isEqualTo(new CabinLayout(48, 0, 0));
    }

    // --- route replica ------------------------------------------------------------------------------

    @Test
    void closedRouteUnassignsItsAircraftOnePerTransaction() {
        AircraftId first = deliveredSmall();
        AircraftId second = deliveredSmall();
        AircraftId elsewhere = deliveredSmall();
        RouteId route = openRoute("LHR", "CDG", 350);
        RouteId other = openRoute("LHR", "DXB", 350);
        assign.assign(new AssignAircraftCommand(PLAYER, first, route, 3));
        assign.assign(new AssignAircraftCommand(PLAYER, second, route, 3));
        assign.assign(new AssignAircraftCommand(PLAYER, elsewhere, other, 3));
        events.published.clear();

        UUID closed = UUID.randomUUID();
        assertThat(replicate.routeClosed(new RouteClosedFact(closed, route, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.APPLIED);
        assertThat(closedRoute.unassignAll(route)).isEqualTo(2);

        assertThat(replica.routes.get(route).status()).isEqualTo(RouteStatus.CLOSED);
        assertThat(events.ofType(AircraftUnassigned.class)).hasSize(2).allSatisfy(e -> {
            assertThat(e.routeId()).isEqualTo(route);
            assertThat(e.reason()).isEqualTo(UnassignReason.ROUTE_CLOSED);
        });
        assertThat(fleet.getAircraft(PLAYER, elsewhere).assignment()).isNotNull();
        // A redelivery: duplicate for the replica, nothing left to unassign.
        assertThat(replicate.routeClosed(new RouteClosedFact(closed, route, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(closedRoute.unassignAll(route)).isZero();
        assertThatThrownBy(() -> assign.assign(new AssignAircraftCommand(PLAYER, first, route, 3)))
                .isInstanceOf(RouteNotActiveException.class);
    }

    @Test
    void replicationTakesTheAdvisoryLockBeforeTheRowLock() {
        RouteId route = new RouteId(UUID.randomUUID());
        replica.locks.clear();
        replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), route, PLAYER, new Iata("LHR"), new Iata("CDG"), 350));
        replicate.routeClosed(new RouteClosedFact(UUID.randomUUID(), route, PLAYER));
        assertThat(replica.locks).containsExactly("replication:" + route, "update:" + route,
                "replication:" + route, "update:" + route);
    }

    @Test
    void theTimeoutJobBatchClaimsOverdueAircraftAndSkipsHeldOnes() {
        AircraftId first = orderSmall().aircraftId();
        AircraftId held = orderSmall().aircraftId();
        clock.advance(TIMEOUT);
        aircraft.heldElsewhere.add(held);

        assertThat(timeout.expireOverdueBatch(25)).isEqualTo(new OverdueBatch(1, 1));
        assertThat(fleet.getAircraft(PLAYER, first).cancelReason()).isEqualTo("fleet.payment_timeout");
        assertThat(fleet.getAircraft(PLAYER, held).status()).isEqualTo(AircraftStatus.PENDING_PAYMENT);

        aircraft.heldElsewhere.clear();
        assertThat(timeout.expireOverdueBatch(25)).isEqualTo(new OverdueBatch(1, 1));
        assertThat(timeout.expireOverdueBatch(25)).isEqualTo(new OverdueBatch(0, 0));
        assertThatThrownBy(() -> timeout.expireOverdueBatch(26)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theWornOutCheckSkipsAnAircraftHeldByAnotherTransaction() {
        AircraftId id = deliveredSmall();
        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 49));
        clock.advance(Duration.ofHours(12));
        aircraft.heldElsewhere.add(id);

        assertThat(wornOut.unassignIfWornOut(id)).isFalse();
        assertThat(aircraft.locks).contains("skip-locked:" + id);

        aircraft.heldElsewhere.clear();
        assertThat(wornOut.unassignIfWornOut(id)).isTrue();
    }

    @Test
    void routeReplicaIsIdempotentAndKeepsTombstones() {
        RouteId route = new RouteId(UUID.randomUUID());
        assertThat(replicate.routeClosed(new RouteClosedFact(UUID.randomUUID(), route, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.APPLIED);
        assertThat(replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), route, PLAYER, new Iata("LHR"),
                new Iata("CDG"), 350))).isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
        assertThat(replica.routes.get(route).status()).isEqualTo(RouteStatus.CLOSED);

        UUID opened = UUID.randomUUID();
        RouteId fresh = new RouteId(UUID.randomUUID());
        RouteOpenedFact fact = new RouteOpenedFact(opened, fresh, PLAYER, new Iata("LHR"), new Iata("CDG"), 350);
        assertThat(replicate.routeOpened(fact)).isEqualTo(ReplicateRoutesUseCase.Outcome.APPLIED);
        assertThat(replicate.routeOpened(fact)).isEqualTo(ReplicateRoutesUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(replica.routes.get(fresh).distanceKm()).isEqualTo(350);
        assertThat(replicate.routeClosed(new RouteClosedFact(UUID.randomUUID(), fresh, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.APPLIED);
        assertThat(replicate.routeClosed(new RouteClosedFact(UUID.randomUUID(), fresh, PLAYER)))
                .isEqualTo(ReplicateRoutesUseCase.Outcome.NO_CHANGE);
    }

    // --- checks, wear, clock -----------------------------------------------------------------------

    @Test
    void checkIsPaidThroughTheWalletAndResetsWear() {
        AircraftId id = deliveredSmall();
        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 49));
        clock.advance(Duration.ofMinutes(168)); // one game week at speed 60
        assertThat(fleet.getAircraft(PLAYER, id).wearPercent()).isEqualTo(16);

        var requested = checks.requestCheck(PLAYER, id, CheckType.A);
        assertThat(requested.cost()).isEqualTo(18_000);
        assertThat(fleet.getAircraft(PLAYER, id).pendingCheck()).isEqualTo(CheckType.A);
        assertThatThrownBy(() -> checks.requestCheck(PLAYER, id, CheckType.D)).isInstanceOf(PaymentPendingException.class);
        RequestId requestId = events.ofType(MaintenanceCheckRequested.class).get(0).requestId();

        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), requestId, PLAYER)))
                .isEqualTo(Outcome.CHECK_COMPLETED);
        AircraftView after = fleet.getAircraft(PLAYER, id);
        assertThat(after.wearPercent()).isZero();
        assertThat(after.pendingCheck()).isNull();
        assertThat(events.ofType(MaintenanceCheckCompleted.class)).hasSize(1);
    }

    @Test
    void checkTimesOutLikeAPurchase() {
        AircraftId id = deliveredSmall();
        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 49));
        clock.advance(Duration.ofMinutes(168));
        checks.requestCheck(PLAYER, id, CheckType.D);
        clock.advance(TIMEOUT);

        assertThat(timeout.overduePayments()).containsExactly(id);
        assertThat(timeout.expireIfOverdue(id)).isTrue();
        assertThat(fleet.getAircraft(PLAYER, id).pendingCheck()).isNull();
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.IN_SERVICE);
    }

    @Test
    void wornOutAircraftLoseTheirRoute() {
        AircraftId id = deliveredSmall();
        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 49));
        assertThat(wornOut.assignedAircraft(null, 10)).containsExactly(id);
        assertThat(wornOut.unassignIfWornOut(id)).isFalse();

        clock.advance(Duration.ofHours(12)); // 30 game days: 84 %
        assertThat(wornOut.unassignIfWornOut(id)).isTrue();
        assertThat(events.ofType(AircraftUnassigned.class)).singleElement()
                .satisfies(e -> assertThat(e.reason()).isEqualTo(UnassignReason.WORN_OUT));
        assertThat(wornOut.assignedAircraft(null, 10)).isEmpty();
    }

    @Test
    void gameClockIsCachedOnceAndOlderSettingsAreIgnored() {
        clocks.clock = null;
        AircraftId id = deliveredSmall();
        assign.assign(new AssignAircraftCommand(PLAYER, id, openRoute("LHR", "CDG", 350), 49));
        clock.advance(Duration.ofMinutes(168));
        assertThat(fleet.getAircraft(PLAYER, id).wearPercent()).isZero(); // clock unknown: no game time passed

        Instant occurred = T0.plusSeconds(1);
        GameWorldStartedFact started = new GameWorldStartedFact(UUID.randomUUID(), occurred,
                Instant.parse("2066-01-01T00:00:00Z"), T0, 60);
        assertThat(gameClock.gameWorldStarted(started)).isEqualTo(CacheGameClockUseCase.Outcome.APPLIED);
        assertThat(gameClock.gameWorldStarted(started)).isEqualTo(CacheGameClockUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(gameClock.gameWorldStarted(new GameWorldStartedFact(UUID.randomUUID(), occurred.minusSeconds(5),
                T0, T0, 1))).isEqualTo(CacheGameClockUseCase.Outcome.STALE_EVENT);
        assertThat(clocks.clock).isEqualTo(new GameClock(Instant.parse("2066-01-01T00:00:00Z"), T0, 60, occurred));
        assertThat(fleet.getAircraft(PLAYER, id).wearPercent()).isEqualTo(16);
    }

    @Test
    void fleetIsNewestFirst() {
        AircraftId first = orderSmall().aircraftId();
        clock.advance(Duration.ofSeconds(1));
        AircraftId second = orderSmall().aircraftId();
        assertThat(fleet.listAircraft(PLAYER)).extracting(AircraftView::aircraftId).containsExactly(second, first);
        Aircraft stored = aircraft.get(first);
        assertThat(stored.model()).isEqualTo(SMALL.snapshot());
    }
}
