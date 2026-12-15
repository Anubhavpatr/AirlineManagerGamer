package com.airlinemanager.fleet.application;

import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryAircraftOrderRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryAircraftRepository;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryDiscountCaps;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelCatalogue;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryModelUnlocks;
import com.airlinemanager.fleet.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.fleet.application.InMemoryFakes.MutableClock;
import com.airlinemanager.fleet.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.fleet.application.port.in.AircraftOrderView;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase.Step;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.fleet.application.port.in.PlaceAircraftOrderCommand;
import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.WalletAnswerCommand;
import com.airlinemanager.fleet.application.service.AircraftOrderService;
import com.airlinemanager.fleet.application.service.DeliveryService;
import com.airlinemanager.fleet.application.service.HandleWalletAnswerService;
import com.airlinemanager.fleet.application.service.OrderFulfilmentService;
import com.airlinemanager.fleet.application.service.PaymentTimeoutService;
import com.airlinemanager.fleet.application.service.UnlockModelsService;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftOrderPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrderRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.exception.ModelLockedException;
import com.airlinemanager.fleet.domain.exception.ModelNotFoundException;
import com.airlinemanager.fleet.domain.exception.OrderNotFoundException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftModel;
import com.airlinemanager.fleet.domain.model.AircraftModelId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.FREIGHTER;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.NO_SEATS;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Multiple-aircraft orders end to end with in-memory fakes (round 11 brief "Tests CI must run", ADR 0039): the
 * quote and the cap, an order paid, rejected, timed out and answered late, fulfilment one aircraft per step and
 * resumed after a crash, the cap replica.
 */
class AircraftOrderUseCasesTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CabinLayout CABIN = new CabinLayout(30, 6, 0);
    static final AircraftModel GATED = new AircraftModel(LONG.id(), LONG.name(), LONG.maker(), LONG.rangeKm(),
            LONG.cruiseKmh(), LONG.category(), LONG.cabinUnits(), LONG.maxBusiness(), LONG.maxFirst(), LONG.price(),
            LONG.checkACost(), LONG.checkDCost(), "AIR-NS-260");

    final List<String> locks = new ArrayList<>();
    final InMemoryAircraftRepository aircraft = new InMemoryAircraftRepository(locks);
    final InMemoryAircraftOrderRepository orders = new InMemoryAircraftOrderRepository(locks);
    final InMemoryModelCatalogue catalogue = new InMemoryModelCatalogue(SMALL, GATED, FREIGHTER);
    final InMemoryModelUnlocks unlocks = new InMemoryModelUnlocks();
    final InMemoryDiscountCaps caps = new InMemoryDiscountCaps();
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final AircraftOrderService service = new AircraftOrderService(catalogue, unlocks, caps, orders, events, clock);
    final HandleWalletAnswerService wallet = new HandleWalletAnswerService(aircraft, orders, inbox, events, clock,
            DeliveryTimes.DEFAULT);
    final PaymentTimeoutService timeout = new PaymentTimeoutService(aircraft, orders, events, clock, TIMEOUT);
    final OrderFulfilmentService fulfilment = new OrderFulfilmentService(orders, aircraft, catalogue, events,
            new Random(7), clock, DeliveryTimes.DEFAULT);
    final DeliveryService delivery = new DeliveryService(aircraft, events, clock);
    final UnlockModelsService research = new UnlockModelsService(catalogue, unlocks, caps, inbox);

    AircraftOrderView place(int quantity) {
        return service.place(new PlaceAircraftOrderCommand(PLAYER, SMALL.id(), CABIN, quantity));
    }

    RequestId requestOf(AircraftOrderView view) {
        return orders.get(view.orderId()).requestId();
    }

    Outcome debited(AircraftOrderView view) {
        return wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), requestOf(view), PLAYER));
    }

    void cap(int capBp) {
        research.researchCompleted(new ResearchCompletedFact(UUID.randomUUID(), clock.instant(), PLAYER, "GEN-FLEET-X",
                List.of(), capBp));
    }

    // --- quote ---------------------------------------------------------------------------------------

    @Test
    void theQuoteUsesTheBaseCapUntilResearchRaisesIt() {
        assertThat(service.quote(PLAYER, SMALL.id(), 3).discountBp()).isEqualTo(300);
        assertThat(service.quote(PLAYER, SMALL.id(), 10).discountBp()).isEqualTo(600);
        assertThat(service.quote(PLAYER, SMALL.id(), 10).capBp()).isEqualTo(600);

        cap(1_000);

        assertThat(service.quote(PLAYER, SMALL.id(), 10).discountBp()).isEqualTo(1_000);
        assertThat(service.quote(PLAYER, SMALL.id(), 10).capBp()).isEqualTo(1_000);
        assertThat(service.quote(OTHER_PLAYER, SMALL.id(), 10).capBp()).isEqualTo(600);
        assertThat(events.published).isEmpty();
    }

    @Test
    void theQuoteChecksQuantityThenModelThenTheResearchGate() {
        assertThatThrownBy(() -> service.quote(PLAYER, new AircraftModelId("XX-99"), 11))
                .isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> service.quote(PLAYER, SMALL.id(), null)).isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> service.quote(PLAYER, new AircraftModelId("XX-99"), 2))
                .isInstanceOf(ModelNotFoundException.class);
        assertThatThrownBy(() -> service.quote(PLAYER, GATED.id(), 2)).isInstanceOf(ModelLockedException.class);

        unlocks.unlock(PLAYER, GATED.id(), "AIR-NS-260", T0);
        assertThat(service.quote(PLAYER, GATED.id(), 2).unitPrice()).isEqualTo(9_500_000 - 142_500);
    }

    // --- placing -------------------------------------------------------------------------------------

    @Test
    void placingWritesTheOrderAndOneDebitForTheTotalWithoutALock() {
        AircraftOrderView view = place(3);

        assertThat(view.status()).isEqualTo(OrderStatus.PAYMENT_PENDING);
        assertThat(view.created()).isZero();
        assertThat(view.aircraftIds()).isEmpty();
        assertThat(view.total()).isEqualTo(3_492_000);
        assertThat(events.ofType(AircraftOrderPaymentRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.amount().amount()).isEqualTo(3_492_000);
            assertThat(e.requestId()).isEqualTo(requestOf(view));
        });
        assertThat(events.published).hasSize(1);
        assertThat(aircraft.size()).isZero();
        assertThat(locks).isEmpty();
        assertThat(service.getOrder(PLAYER, view.orderId())).isEqualTo(view);
    }

    /** Round 13 (ADR 0045): freighters go through the same order, their research gate and the no-seats rule. */
    @Test
    void freightersAreOrderedLikeAnyAircraftButWithoutSeats() {
        assertThatThrownBy(() -> service.place(new PlaceAircraftOrderCommand(PLAYER, FREIGHTER.id(), NO_SEATS, 2)))
                .isInstanceOf(ModelLockedException.class);
        unlocks.unlock(PLAYER, FREIGHTER.id(), "CRG-AF-60", T0);
        assertThatThrownBy(() -> service.place(new PlaceAircraftOrderCommand(PLAYER, FREIGHTER.id(), CABIN, 2)))
                .isInstanceOf(InvalidCabinException.class);
        assertThat(events.published).isEmpty();

        AircraftOrderView view = service.place(new PlaceAircraftOrderCommand(PLAYER, FREIGHTER.id(), NO_SEATS, 2));
        debited(view);
        fulfilment.fulfilNext(view.orderId());
        fulfilment.fulfilNext(view.orderId());

        assertThat(service.getOrder(PLAYER, view.orderId()).aircraftIds()).hasSize(2).allSatisfy(id ->
                assertThat(aircraft.get(id).model().cargoTonnes()).isEqualTo(60));
    }

    @Test
    void placingRefusesBadQuantitiesCabinsAndLockedModels() {
        assertThatThrownBy(() -> place(11)).isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> place(0)).isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> service.place(new PlaceAircraftOrderCommand(PLAYER, SMALL.id(),
                new CabinLayout(300, 6, 0), 2))).isInstanceOf(InvalidCabinException.class);
        assertThatThrownBy(() -> service.place(new PlaceAircraftOrderCommand(PLAYER, GATED.id(),
                new CabinLayout(200, 20, 0), 2))).isInstanceOf(ModelLockedException.class);
        assertThat(orders.orders).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void anotherPlayersOrderIsNotFound() {
        AircraftOrderView view = place(2);
        assertThatThrownBy(() -> service.getOrder(OTHER_PLAYER, view.orderId()))
                .isInstanceOf(OrderNotFoundException.class);
        assertThatThrownBy(() -> service.getOrder(PLAYER, AircraftOrderId.newId()))
                .isInstanceOf(OrderNotFoundException.class);
    }

    // --- the saga --------------------------------------------------------------------------------------

    @Test
    void aPaidOrderGetsItsAircraftOnePerStepAndCompletes() {
        AircraftOrderView view = place(3);
        events.published.clear();

        assertThat(debited(view)).isEqualTo(Outcome.ORDER_PAID);
        assertThat(service.getOrder(PLAYER, view.orderId()).status()).isEqualTo(OrderStatus.PAID);
        assertThat(fulfilment.claimPaid(null, 25)).containsExactly(view.orderId());

        locks.clear();
        clock.advance(Duration.ofSeconds(15));
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.CREATED);
        // lock order: the order row, then the registrations, then the new aircraft row
        assertThat(locks).containsExactly("skip-locked:" + view.orderId(), "registrations:" + PLAYER,
                "insert:" + orders.get(view.orderId()).aircraftIds().get(0));
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.CREATED);
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.COMPLETED);
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.NOTHING_TO_DO);

        AircraftOrderView done = service.getOrder(PLAYER, view.orderId());
        assertThat(done.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(done.created()).isEqualTo(3);
        assertThat(done.aircraftIds()).hasSize(3).doesNotHaveDuplicates();
        assertThat(fulfilment.claimPaid(null, 25)).isEmpty();

        List<Aircraft> planes = done.aircraftIds().stream().map(aircraft::get).toList();
        assertThat(planes).allSatisfy(p -> {
            assertThat(p.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
            assertThat(p.price().amount()).isEqualTo(1_164_000);
            assertThat(p.isOwnedBy(PLAYER)).isTrue();
            assertThat(p.cabin()).isEqualTo(CABIN);
            assertThat(p.pendingRequest()).isEmpty();
        });
        assertThat(planes.stream().map(Aircraft::registration).distinct()).hasSize(3);
        // per aircraft: AircraftOrdered then AircraftDeliveryScheduled; no debit per aircraft
        assertThat(events.types()).containsExactly("AircraftOrdered", "AircraftDeliveryScheduled", "AircraftOrdered",
                "AircraftDeliveryScheduled", "AircraftOrdered", "AircraftDeliveryScheduled");
        assertThat(events.ofType(AircraftOrdered.class)).allSatisfy(e -> {
            assertThat(e.requestId()).isEqualTo(requestOf(view));
            assertThat(e.price().amount()).isEqualTo(1_164_000);
        });
        assertThat(events.ofType(AircraftPaymentRequested.class)).isEmpty();

        // the existing delivery job delivers them like any paid aircraft
        clock.advance(Duration.ofMinutes(10));
        assertThat(delivery.deliverDueBatch(25).delivered()).isEqualTo(3);
        assertThat(done.aircraftIds().stream().map(aircraft::get).map(Aircraft::status))
                .containsOnly(AircraftStatus.IN_SERVICE);
    }

    @Test
    void aRejectedOrderCreatesNothing() {
        AircraftOrderView view = place(2);

        Outcome outcome = wallet.handle(WalletAnswerCommand.rejected(UUID.randomUUID(), requestOf(view), PLAYER,
                new CancelReason("wallet.insufficient_funds")));

        assertThat(outcome).isEqualTo(Outcome.ORDER_REJECTED);
        assertThat(service.getOrder(PLAYER, view.orderId()).status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(fulfilment.claimPaid(null, 25)).isEmpty();
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.NOTHING_TO_DO);
        assertThat(aircraft.size()).isZero();
        assertThat(debited(view)).isEqualTo(Outcome.NO_CHANGE);
    }

    @Test
    void anUnansweredOrderTimesOutAndALateDebitIsRefundedOnce() {
        AircraftOrderView view = place(2);
        events.published.clear();

        clock.advance(TIMEOUT.minusSeconds(1));
        assertThat(timeout.expireOverdueOrderBatch(25).expired()).isZero();
        clock.advance(Duration.ofSeconds(1));
        assertThat(timeout.expireOverdueOrderBatch(25).expired()).isEqualTo(1);
        assertThat(service.getOrder(PLAYER, view.orderId()).status()).isEqualTo(OrderStatus.TIMED_OUT);
        assertThat(timeout.expireOverdueOrderBatch(25).claimed()).isZero();

        clock.advance(Duration.ofMinutes(1));
        assertThat(debited(view)).isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(events.ofType(AircraftOrderRefundRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount().amount()).isEqualTo(view.total()));
        assertThat(debited(view)).isEqualTo(Outcome.NO_CHANGE); // another delivery of a late debit
        assertThat(events.ofType(AircraftOrderRefundRequested.class)).hasSize(1);
        assertThat(fulfilment.claimPaid(null, 25)).isEmpty();
        assertThat(aircraft.size()).isZero();
    }

    @Test
    void theWalletAnswerIsDeduplicatedAndOtherPlayersRequestsAreIgnored() {
        AircraftOrderView view = place(2);
        UUID eventId = UUID.randomUUID();

        assertThat(wallet.handle(WalletAnswerCommand.debited(eventId, requestOf(view), OTHER_PLAYER)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(wallet.handle(WalletAnswerCommand.debited(UUID.randomUUID(), RequestId.newId(), PLAYER)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        UUID paid = UUID.randomUUID();
        assertThat(wallet.handle(WalletAnswerCommand.debited(paid, requestOf(view), PLAYER)))
                .isEqualTo(Outcome.ORDER_PAID);
        assertThat(wallet.handle(WalletAnswerCommand.debited(paid, requestOf(view), PLAYER)))
                .isEqualTo(Outcome.DUPLICATE_EVENT);
        // the aircraft lookup comes first, then the order
        assertThat(locks).containsSubsequence("request:" + requestOf(view), "request:" + requestOf(view));
    }

    @Test
    void theTimeoutClaimNeverTouchesAPaidOrderAndSkipsOneHeldElsewhere() {
        AircraftOrderView paidOrder = place(2);
        debited(paidOrder);
        AircraftOrderView held = place(2);
        orders.heldElsewhere.add(held.orderId());

        clock.advance(TIMEOUT.plusMinutes(1));

        assertThat(timeout.expireOverdueOrderBatch(25).claimed()).isZero();
        assertThat(service.getOrder(PLAYER, paidOrder.orderId()).status()).isEqualTo(OrderStatus.PAID);
        orders.heldElsewhere.clear();
        assertThat(timeout.expireOverdueOrderBatch(25).expired()).isEqualTo(1);
    }

    // --- fulfilment after a crash ----------------------------------------------------------------------

    @Test
    void fulfilmentResumesAfterACrashBetweenTwoAircraftWithoutADuplicate() {
        AircraftOrderView view = place(3);
        debited(view);
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.CREATED);

        // A new replica after a crash: its own service instance, the same database.
        OrderFulfilmentService restarted = new OrderFulfilmentService(orders, aircraft, catalogue, events,
                new Random(7), clock, DeliveryTimes.DEFAULT);
        assertThat(restarted.claimPaid(null, 25)).containsExactly(view.orderId());
        assertThat(restarted.fulfilNext(view.orderId())).isEqualTo(Step.CREATED);
        assertThat(restarted.fulfilNext(view.orderId())).isEqualTo(Step.COMPLETED);

        assertThat(aircraft.size()).isEqualTo(3);
        assertThat(service.getOrder(PLAYER, view.orderId()).aircraftIds()).hasSize(3).doesNotHaveDuplicates();
        assertThat(events.ofType(AircraftOrdered.class)).hasSize(3);
        assertThat(events.ofType(AircraftDeliveryScheduled.class)).hasSize(3);
    }

    @Test
    void anAircraftThatAlreadyExistsStopsTheStepOnThePrimaryKey() {
        AircraftOrderView view = place(2);
        debited(view);
        AircraftOrder order = orders.get(view.orderId());
        AircraftId next = order.nextAircraftId();
        // the v5 id is already taken (a step that inserted its aircraft but whose order update was lost)
        aircraft.save(Aircraft.fromPaidOrder(next, PLAYER, SMALL, CABIN, new Registration("AM-0000"),
                order.unitPrice(), order.requestId(), order.nextPurchaseRequestId(), DeliveryTimes.DEFAULT, T0));

        assertThatThrownBy(() -> fulfilment.fulfilNext(view.orderId())).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("duplicate key");

        assertThat(aircraft.size()).isEqualTo(1);
        assertThat(orders.get(view.orderId()).created()).isZero();
    }

    @Test
    void anOrderHeldElsewhereIsSkipped() {
        AircraftOrderView view = place(2);
        debited(view);
        orders.heldElsewhere.add(view.orderId());

        assertThat(fulfilment.claimPaid(null, 25)).isEmpty();
        assertThat(fulfilment.fulfilNext(view.orderId())).isEqualTo(Step.HELD_ELSEWHERE);
        assertThat(aircraft.size()).isZero();
    }

    @Test
    void theClaimPagesByOrderId() {
        List<AircraftOrderId> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            AircraftOrderView view = place(1);
            debited(view);
            ids.add(view.orderId());
        }
        ids.sort((a, b) -> a.value().compareTo(b.value()));

        assertThat(fulfilment.claimPaid(null, 2)).containsExactly(ids.get(0), ids.get(1));
        assertThat(fulfilment.claimPaid(ids.get(1), 2)).containsExactly(ids.get(2));
        assertThatThrownBy(() -> fulfilment.claimPaid(null, 26)).isInstanceOf(IllegalArgumentException.class);
    }

    // --- the cap replica --------------------------------------------------------------------------------

    @Test
    void theCapIsReplicatedOnceAndTheLargestWins() {
        UUID eventId = UUID.randomUUID();
        ResearchCompletedFact fleet2 = new ResearchCompletedFact(eventId, T0, PLAYER, "GEN-FLEET-2", List.of(), 1_000);

        assertThat(research.researchCompleted(fleet2).capRaised()).isTrue();
        assertThat(research.researchCompleted(fleet2).duplicateEvent()).isTrue();
        assertThat(research.researchCompleted(new ResearchCompletedFact(UUID.randomUUID(), T0, PLAYER, "GEN-FLEET-1",
                List.of(), 800)).capRaised()).isFalse();
        assertThat(caps.find(PLAYER).capBp()).isEqualTo(1_000);
        assertThat(research.researchCompleted(new ResearchCompletedFact(UUID.randomUUID(), T0, PLAYER, "GEN-FLEET-3",
                List.of(), 1_200)).capRaised()).isTrue();
        assertThat(caps.find(PLAYER).capBp()).isEqualTo(1_200);
        assertThat(caps.locks).containsOnly("cap:" + PLAYER);
    }

    @Test
    void anInvalidCapOrNoCapChangesNothing() {
        assertThat(research.researchCompleted(new ResearchCompletedFact(UUID.randomUUID(), T0, PLAYER, "X", List.of(),
                0)).capRaised()).isFalse();
        assertThat(research.researchCompleted(new ResearchCompletedFact(UUID.randomUUID(), T0, PLAYER, "X",
                List.of())).capRaised()).isFalse();
        assertThat(caps.caps).isEmpty();
        assertThat(caps.find(PLAYER).effectiveBp()).isEqualTo(600);
    }

    @Test
    void theCapAppliesToOrdersPlacedAfterIt() {
        AircraftOrderView before = place(10);
        cap(1_200);
        AircraftOrderView after = place(10);

        assertThat(before.discountBp()).isEqualTo(600);
        assertThat(after.discountBp()).isEqualTo(1_200);
        assertThat(service.getOrder(PLAYER, before.orderId()).discountBp()).isEqualTo(600);
    }

    @Test
    void anOrderOfAnotherPlayerUsesThatPlayersCap() {
        cap(1_200);
        AircraftOrderView other = service.place(new PlaceAircraftOrderCommand(OTHER_PLAYER, SMALL.id(), CABIN, 10));
        assertThat(other.discountBp()).isEqualTo(600);
    }
}
