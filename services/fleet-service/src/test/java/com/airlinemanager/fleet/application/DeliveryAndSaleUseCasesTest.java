package com.airlinemanager.fleet.application;

import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryAircraftRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryGameClockRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelCatalogue;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryRouteReplica;
import com.airlinemanager.fleet.application.InMemoryFakes.MutableClock;
import com.airlinemanager.fleet.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftView;
import com.airlinemanager.fleet.application.port.in.AssignAircraftCommand;
import com.airlinemanager.fleet.application.port.in.DeliveryBatch;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.fleet.application.port.in.OrderAircraftCommand;
import com.airlinemanager.fleet.application.port.in.RouteOpenedFact;
import com.airlinemanager.fleet.application.port.in.SaleQuoteView;
import com.airlinemanager.fleet.application.port.in.SaleView;
import com.airlinemanager.fleet.application.port.in.SellAircraftCommand;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.service.AircraftAssigner;
import com.airlinemanager.fleet.application.service.AssignAircraftService;
import com.airlinemanager.fleet.application.service.DeliveryService;
import com.airlinemanager.fleet.application.service.GetFleetService;
import com.airlinemanager.fleet.application.service.GetSaleQuoteService;
import com.airlinemanager.fleet.application.service.HandleWalletAnswerService;
import com.airlinemanager.fleet.application.service.OrderAircraftService;
import com.airlinemanager.fleet.application.service.ReplicateRoutesService;
import com.airlinemanager.fleet.application.service.RouteCategoryStore;
import com.airlinemanager.fleet.application.service.RouteResolver;
import com.airlinemanager.fleet.application.service.SellAircraftService;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftSaleCreditRequested;
import com.airlinemanager.fleet.domain.event.AircraftSold;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotFoundException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.Iata;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RequestPurpose;
import com.airlinemanager.fleet.domain.model.RequestState;
import com.airlinemanager.fleet.domain.model.RouteId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Random;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 6 use cases with in-memory fakes (ADR 0020): delivery job work, sale quote, sale and its price guard. */
class DeliveryAndSaleUseCasesTest {

    final InMemoryAircraftRepository aircraft = new InMemoryAircraftRepository();
    final InMemoryModelCatalogue catalogue = new InMemoryModelCatalogue(LONG, SMALL);
    final InMemoryRouteReplica replica = new InMemoryRouteReplica();
    final InMemoryFakes.FakeRunwayCategories runways = new InMemoryFakes.FakeRunwayCategories()
            .with("LHR", 9).with("CDG", 10);
    final InMemoryGameClockRepository clocks = new InMemoryGameClockRepository(CLOCK);
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final OrderAircraftService order = new OrderAircraftService(catalogue, aircraft, new InMemoryFakes.InMemoryModelUnlocks(), events, new Random(1), clock);
    final HandleWalletAnswerService wallet = new HandleWalletAnswerService(aircraft,
            new InMemoryFakes.InMemoryAircraftOrderRepository(), inbox, events, clock,
            DeliveryTimes.DEFAULT);
    final DeliveryService delivery = new DeliveryService(aircraft, events, clock);
    final GetFleetService fleet = new GetFleetService(aircraft, clocks, clock);
    final GetSaleQuoteService quotes = new GetSaleQuoteService(aircraft, clocks, clock);
    final SellAircraftService sell = new SellAircraftService(aircraft, clocks, events, clock);
    final ReplicateRoutesService replicate = new ReplicateRoutesService(replica, inbox);
    final AssignAircraftService assign = new AssignAircraftService(aircraft,
            new RouteResolver(replica, runways, new RouteCategoryStore(replica)),
            new AircraftAssigner(aircraft, replica, clocks, events, clock));

    AircraftId paid(OrderAircraftCommand command) {
        AircraftId id = order.order(command).aircraftId();
        RequestId purchase = aircraft.get(id).purchaseRequest().requestId();
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchase, PLAYER)))
                .isEqualTo(Outcome.DELIVERY_SCHEDULED);
        return id;
    }

    AircraftId paidSmall() {
        return paid(new OrderAircraftCommand(PLAYER, SMALL.id(), new CabinLayout(30, 6, 0)));
    }

    AircraftId inService() {
        AircraftId id = paidSmall();
        clock.advance(Duration.ofMinutes(10));
        delivery.deliverDueBatch(25);
        events.published.clear();
        return id;
    }

    // --- delivery --------------------------------------------------------------------------------

    @Test
    void aPaidPurchaseIsInDeliveryUntilItsDueTimeThenTheJobDeliversItOnce() {
        AircraftId small = paidSmall(); // 10 min
        AircraftId heavy = paid(new OrderAircraftCommand(PLAYER, LONG.id(), new CabinLayout(200, 20, 10))); // 60 min

        AircraftView view = fleet.getAircraft(PLAYER, small);
        assertThat(view.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
        assertThat(view.deliveryDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(10)));
        assertThat(view.deliveredAt()).isNull();
        AircraftDeliveryScheduled scheduled = events.ofType(AircraftDeliveryScheduled.class).get(0);
        assertThat(scheduled.aircraftId()).isEqualTo(small);
        assertThat(scheduled.deliveryDueAt()).isEqualTo(T0.plus(Duration.ofMinutes(10)));
        assertThat(events.ofType(AircraftDelivered.class)).isEmpty();

        clock.advance(Duration.ofMinutes(10).minusSeconds(1));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(0, 0));

        clock.advance(Duration.ofSeconds(1));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(1, 1));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(0, 0));
        Instant deliveredAt = T0.plus(Duration.ofMinutes(10));
        assertThat(fleet.getAircraft(PLAYER, small).status()).isEqualTo(AircraftStatus.IN_SERVICE);
        assertThat(fleet.getAircraft(PLAYER, small).deliveredAt()).isEqualTo(deliveredAt);
        assertThat(fleet.getAircraft(PLAYER, small).deliveryDueAt()).isNull();
        assertThat(fleet.getAircraft(PLAYER, heavy).status()).isEqualTo(AircraftStatus.IN_DELIVERY);
        assertThat(events.ofType(AircraftDelivered.class)).singleElement()
                .satisfies(e -> assertThat(e.aircraftId()).isEqualTo(small));

        clock.advance(Duration.ofMinutes(50));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(1, 1));
        assertThat(fleet.getAircraft(PLAYER, heavy).status()).isEqualTo(AircraftStatus.IN_SERVICE);
        assertThat(aircraft.locks).contains("skip-locked:" + small, "skip-locked:" + heavy);
    }

    @Test
    void theDeliveryClaimSkipsAnAircraftHeldElsewhereAndTakesItNextRun() {
        AircraftId held = paidSmall();
        AircraftId free = paidSmall();
        clock.advance(Duration.ofMinutes(10));
        aircraft.heldElsewhere.add(held);

        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(1, 1));
        assertThat(fleet.getAircraft(PLAYER, free).status()).isEqualTo(AircraftStatus.IN_SERVICE);
        assertThat(fleet.getAircraft(PLAYER, held).status()).isEqualTo(AircraftStatus.IN_DELIVERY);

        aircraft.heldElsewhere.clear();
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(1, 1));
        assertThat(fleet.getAircraft(PLAYER, held).status()).isEqualTo(AircraftStatus.IN_SERVICE);
    }

    @Test
    void theDeliveryBatchIsAtMost25() {
        for (int i = 0; i < 30; i++) {
            paidSmall();
        }
        clock.advance(Duration.ofMinutes(10));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(25, 25));
        assertThat(delivery.deliverDueBatch(25)).isEqualTo(new DeliveryBatch(5, 5));
        assertThatThrownBy(() -> delivery.deliverDueBatch(26)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> delivery.deliverDueBatch(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anAircraftInDeliveryCannotBeAssignedOrSold() {
        AircraftId id = paidSmall();
        RouteId route = new RouteId(UUID.randomUUID());
        replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), route, PLAYER, new Iata("LHR"), new Iata("CDG"),
                350));

        assertThatThrownBy(() -> assign.assign(new AssignAircraftCommand(PLAYER, id, route, 1)))
                .isInstanceOf(AircraftNotInServiceException.class);
        assertThatThrownBy(() -> sell.sell(new SellAircraftCommand(PLAYER, id, 0)))
                .isInstanceOf(AircraftNotInServiceException.class);
        assertThatThrownBy(() -> quotes.quote(PLAYER, id)).isInstanceOf(AircraftNotInServiceException.class);
    }

    // --- sale ------------------------------------------------------------------------------------

    @Test
    void aQuoteIsTheCurrentValue() {
        AircraftId id = inService();

        assertThat(quotes.quote(PLAYER, id)).isEqualTo(new SaleQuoteView(id, 960_000, 120_000, 1, 0));
        assertThatThrownBy(() -> quotes.quote(OTHER_PLAYER, id)).isInstanceOf(AircraftNotFoundException.class);
        assertThat(aircraft.locks).noneMatch(l -> l.startsWith("update:")); // read without locks
    }

    @Test
    void sellingUnderTheRowLockPublishesTheSaleAndTheCreditAndHidesTheAircraftFromTheList() {
        AircraftId id = inService();
        AircraftId kept = inService();
        long quoted = quotes.quote(PLAYER, id).value();

        SaleView sale = sell.sell(new SellAircraftCommand(PLAYER, id, quoted));

        assertThat(sale.value()).isEqualTo(960_000);
        assertThat(aircraft.locks).contains("update:" + id);
        assertThat(events.types()).containsExactly("AircraftSold", "AircraftSaleCreditRequested");
        AircraftSold sold = events.ofType(AircraftSold.class).get(0);
        assertThat(sold.value()).isEqualTo(Money.cash(960_000));
        assertThat(sold.requestId()).isEqualTo(sale.requestId());
        AircraftSaleCreditRequested credit = events.ofType(AircraftSaleCreditRequested.class).get(0);
        assertThat(credit.requestId()).isEqualTo(sale.requestId());
        assertThat(credit.amount()).isEqualTo(Money.cash(960_000));

        var stored = aircraft.get(id);
        assertThat(stored.status()).isEqualTo(AircraftStatus.SOLD);
        assertThat(stored.saleRequest().orElseThrow().purpose()).isEqualTo(RequestPurpose.SALE);
        assertThat(stored.saleRequest().orElseThrow().state()).isEqualTo(RequestState.PAID);
        assertThat(fleet.listAircraft(PLAYER)).extracting(AircraftView::aircraftId).containsExactly(kept);
        assertThat(fleet.getAircraft(PLAYER, id).status()).isEqualTo(AircraftStatus.SOLD); // kept for history

        events.published.clear();
        assertThatThrownBy(() -> sell.sell(new SellAircraftCommand(PLAYER, id, 0)))
                .isInstanceOf(AircraftNotInServiceException.class);
        assertThat(events.published).isEmpty();
    }

    @Test
    void thePriceGuardRefusesAStaleQuoteAndChangesNothing() {
        AircraftId id = inService();
        long quoted = quotes.quote(PLAYER, id).value();
        clock.advance(Duration.ofHours(12)); // 30 game days: age band 2

        assertThatThrownBy(() -> sell.sell(new SellAircraftCommand(PLAYER, id, quoted)))
                .isInstanceOf(SaleValueChangedException.class)
                .hasFieldOrPropertyWithValue("code", "fleet.sale_value_changed");
        assertThat(aircraft.get(id).status()).isEqualTo(AircraftStatus.IN_SERVICE);
        assertThat(events.published).isEmpty();

        long requoted = quotes.quote(PLAYER, id).value();
        assertThat(requoted).isEqualTo(840_000);
        assertThat(sell.sell(new SellAircraftCommand(PLAYER, id, requoted)).value()).isEqualTo(840_000);
    }

    @Test
    void anAssignedAircraftOrSomeoneElsesCannotBeSold() {
        AircraftId id = inService();
        RouteId route = new RouteId(UUID.randomUUID());
        replicate.routeOpened(new RouteOpenedFact(UUID.randomUUID(), route, PLAYER, new Iata("LHR"), new Iata("CDG"),
                350));
        assign.assign(new AssignAircraftCommand(PLAYER, id, route, 10));
        events.published.clear();

        assertThatThrownBy(() -> sell.sell(new SellAircraftCommand(PLAYER, id, 0)))
                .isInstanceOf(AircraftAssignedException.class);
        assertThatThrownBy(() -> sell.sell(new SellAircraftCommand(OTHER_PLAYER, id, 0)))
                .isInstanceOf(AircraftNotFoundException.class);
        assertThat(events.published).isEmpty();
    }

    @Test
    void aLateDebitAnswerForTheSoldAircraftsPurchaseChangesNothing() {
        AircraftId id = inService();
        sell.sell(new SellAircraftCommand(PLAYER, id, 0));
        events.published.clear();
        RequestId purchase = aircraft.get(id).purchaseRequest().requestId();

        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), purchase, PLAYER)))
                .isEqualTo(Outcome.NO_CHANGE);
        assertThat(events.published).isEmpty();
    }
}
