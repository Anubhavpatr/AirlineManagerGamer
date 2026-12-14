package com.airlinemanager.fleet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftOrderPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrderRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.InvalidQuantityException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftOrder;
import com.airlinemanager.fleet.domain.model.AircraftOrderId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.NameBasedUuid;
import com.airlinemanager.fleet.domain.model.OrderPaymentOutcome;
import com.airlinemanager.fleet.domain.model.OrderStatus;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RequestPurpose;
import com.airlinemanager.fleet.domain.model.RequestState;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The order states and the fulfilment step (round 11 brief F-b, ADR 0039). */
class AircraftOrderTest {

    static final CabinLayout CABIN = new CabinLayout(30, 6, 0);
    static final Duration TIMEOUT = Duration.ofMinutes(10);
    final AircraftOrderId id = AircraftOrderId.newId();
    final RequestId request = RequestId.newId();

    AircraftOrder place(int quantity) {
        return AircraftOrder.place(id, PLAYER, SMALL, CABIN, quantity, 600, request, T0);
    }

    AircraftOrder paid(int quantity) {
        AircraftOrder order = place(quantity);
        order.pullDomainEvents();
        order.confirmPayment(request, T0.plusSeconds(1));
        return order;
    }

    @Test
    void placingPricesTheOrderAndAsksForOneDebitOfTheTotal() {
        AircraftOrder order = place(3);

        assertThat(order.status()).isEqualTo(OrderStatus.PAYMENT_PENDING);
        assertThat(order.discountBp()).isEqualTo(300);
        assertThat(order.unitPrice()).isEqualTo(Money.cash(1_164_000));
        assertThat(order.total()).isEqualTo(Money.cash(3_492_000));
        assertThat(order.created()).isZero();
        assertThat(order.aircraftIds()).isEmpty();
        assertThat(order.resolvedAt()).isEmpty();
        assertThat(order.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AircraftOrderPaymentRequested.class,
                e -> {
                    assertThat(e.requestId()).isEqualTo(request);
                    assertThat(e.amount()).isEqualTo(Money.cash(3_492_000));
                    assertThat(e.orderId()).isEqualTo(id);
                    assertThat(e.playerId()).isEqualTo(PLAYER);
                });
    }

    @Test
    void placingChecksTheQuantityThenTheCabin() {
        assertThatThrownBy(() -> place(11)).isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> AircraftOrder.place(id, PLAYER, SMALL, new CabinLayout(300, 6, 0), 0, 600, request,
                T0)).isInstanceOf(InvalidQuantityException.class);
        assertThatThrownBy(() -> AircraftOrder.place(id, PLAYER, SMALL, new CabinLayout(300, 6, 0), 2, 600, request,
                T0)).isInstanceOf(InvalidCabinException.class);
    }

    @Test
    void aDebitPaysThePendingOrderOnce() {
        AircraftOrder order = place(2);

        assertThat(order.confirmPayment(request, T0.plusSeconds(5))).isEqualTo(OrderPaymentOutcome.PAID);
        assertThat(order.status()).isEqualTo(OrderStatus.PAID);
        assertThat(order.resolvedAt()).contains(T0.plusSeconds(5));
        assertThat(order.confirmPayment(request, T0.plusSeconds(6))).isEqualTo(OrderPaymentOutcome.NO_CHANGE);
        assertThat(order.rejectPayment(request, T0.plusSeconds(7))).isEqualTo(OrderPaymentOutcome.NO_CHANGE);
        assertThat(order.status()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    void aRejectionEndsThePendingOrder() {
        AircraftOrder order = place(2);

        assertThat(order.rejectPayment(request, T0.plusSeconds(5))).isEqualTo(OrderPaymentOutcome.REJECTED);
        assertThat(order.status()).isEqualTo(OrderStatus.REJECTED);
        assertThat(order.hasAircraftToCreate()).isFalse();
        assertThat(order.confirmPayment(request, T0.plusSeconds(6))).isEqualTo(OrderPaymentOutcome.NO_CHANGE);
    }

    @Test
    void anAnswerToAnotherRequestIsAMismatch() {
        AircraftOrder order = place(2);
        assertThatThrownBy(() -> order.confirmPayment(RequestId.newId(), T0))
                .isInstanceOf(InvariantViolationException.class).hasFieldOrPropertyWithValue("code",
                        Aircraft.REQUEST_MISMATCH);
    }

    @Test
    void theTimeoutEndsAnUnansweredOrderAndALateDebitIsRefundedOnce() {
        AircraftOrder order = place(2);
        order.pullDomainEvents();

        assertThat(order.expireOverduePayment(T0.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(order.expireOverduePayment(T0.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(order.status()).isEqualTo(OrderStatus.TIMED_OUT);
        assertThat(order.expireOverduePayment(T0.plus(TIMEOUT).plusSeconds(1), TIMEOUT)).isFalse();

        assertThat(order.confirmPayment(request, T0.plus(TIMEOUT).plusSeconds(30)))
                .isEqualTo(OrderPaymentOutcome.REFUND_REQUESTED);
        RequestId refund = new RequestId(NameBasedUuid.v5("order:" + id + ":refund"));
        assertThat(order.refundRequestId()).contains(refund);
        assertThat(order.pullDomainEvents()).singleElement().isInstanceOfSatisfying(AircraftOrderRefundRequested.class,
                e -> {
                    assertThat(e.refundRequestId()).isEqualTo(refund);
                    assertThat(e.amount()).isEqualTo(order.total());
                    assertThat(e.paidRequestId()).isEqualTo(request);
                });
        assertThat(order.confirmPayment(request, T0.plus(TIMEOUT).plusSeconds(31)))
                .isEqualTo(OrderPaymentOutcome.NO_CHANGE);
        assertThat(order.pullDomainEvents()).isEmpty();
    }

    @Test
    void aPaidOrderIsNeverTimedOut() {
        AircraftOrder order = paid(2);
        assertThat(order.isPaymentOverdue(T0.plus(TIMEOUT).plusSeconds(60), TIMEOUT)).isFalse();
        assertThat(order.expireOverduePayment(T0.plus(TIMEOUT).plusSeconds(60), TIMEOUT)).isFalse();
    }

    @Test
    void oneAircraftPerStepAndCompletedAtTheQuantity() {
        AircraftOrder order = paid(3);

        AircraftId first = order.nextAircraftId();
        assertThat(first).isEqualTo(new AircraftId(NameBasedUuid.v5("order:" + id + ":1")));
        assertThat(order.nextAircraftId()).isEqualTo(first); // asking again does not move on
        assertThat(order.recordAircraftCreated(first)).isFalse();
        assertThat(order.created()).isEqualTo(1);
        assertThat(order.status()).isEqualTo(OrderStatus.PAID);

        AircraftId second = order.nextAircraftId();
        assertThat(second).isNotEqualTo(first);
        assertThat(order.recordAircraftCreated(second)).isFalse();
        assertThat(order.recordAircraftCreated(order.nextAircraftId())).isTrue();

        assertThat(order.status()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(order.created()).isEqualTo(3);
        assertThat(order.aircraftIds()).hasSize(3).startsWith(first, second).doesNotHaveDuplicates();
        assertThat(order.hasAircraftToCreate()).isFalse();
        assertThatThrownBy(order::nextAircraftId).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void onlyTheNextAircraftCanBeCountedAndOnlyOnAPaidOrder() {
        AircraftOrder pending = place(2);
        assertThat(pending.hasAircraftToCreate()).isFalse();
        assertThatThrownBy(pending::nextAircraftId).isInstanceOf(InvariantViolationException.class);

        AircraftOrder order = paid(2);
        assertThatThrownBy(() -> order.recordAircraftCreated(AircraftId.newId()))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(order.created()).isZero();
    }

    @Test
    void theIdsAreTheSameForTheSameOrderAndDifferForAnother() {
        AircraftOrder a = paid(10);
        AircraftOrder again = AircraftOrder.restore(a.id(), PLAYER, a.modelId(), a.cabin(), 10, a.unitPrice(),
                a.discountBp(), a.total(), a.requestId(), OrderStatus.PAID, 0, T0, T0, null);
        AircraftOrder other = AircraftOrder.place(AircraftOrderId.newId(), PLAYER, SMALL, CABIN, 10, 600,
                RequestId.newId(), T0);
        assertThat(again.nextAircraftId()).isEqualTo(a.nextAircraftId());
        assertThat(again.nextPurchaseRequestId()).isEqualTo(a.nextPurchaseRequestId());
        assertThat(a.nextPurchaseRequestId().value()).isNotEqualTo(a.nextAircraftId().value());

        var ids = new HashSet<UUID>();
        for (int n = 0; n < 10; n++) {
            ids.add(a.nextAircraftId().value());
            a.recordAircraftCreated(a.nextAircraftId());
        }
        assertThat(ids).hasSize(10);
        assertThat(ids).doesNotContain(other.id().value());
        assertThat(a.aircraftIds().get(0).value().version()).isEqualTo(5);
    }

    @Test
    void restoreChecksTheInvariants() {
        AircraftOrder o = place(2);
        assertThatThrownBy(() -> AircraftOrder.restore(o.id(), PLAYER, o.modelId(), o.cabin(), 2, o.unitPrice(),
                o.discountBp(), Money.cash(1), o.requestId(), OrderStatus.PAYMENT_PENDING, 0, T0, null, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> AircraftOrder.restore(o.id(), PLAYER, o.modelId(), o.cabin(), 2, o.unitPrice(),
                o.discountBp(), o.total(), o.requestId(), OrderStatus.COMPLETED, 1, T0, T0, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> AircraftOrder.restore(o.id(), PLAYER, o.modelId(), o.cabin(), 2, o.unitPrice(),
                o.discountBp(), o.total(), o.requestId(), OrderStatus.REJECTED, 1, T0, T0, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> AircraftOrder.restore(o.id(), PLAYER, o.modelId(), o.cabin(), 2, o.unitPrice(),
                o.discountBp(), o.total(), o.requestId(), OrderStatus.PAID, 0, T0, T0, RequestId.newId()))
                .isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void anOrdersAircraftStartsInDeliveryAlreadyPaidWithTheUsualEvents() {
        AircraftOrder order = paid(3);
        AircraftId aircraftId = order.nextAircraftId();
        RequestId purchase = order.nextPurchaseRequestId();

        Aircraft plane = Aircraft.fromPaidOrder(aircraftId, PLAYER, SMALL, CABIN, new Registration("AM-7Q2K"),
                order.unitPrice(), request, purchase, DeliveryTimes.DEFAULT, T0.plusSeconds(20));

        assertThat(plane.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
        assertThat(plane.deliveryDueAt()).contains(T0.plusSeconds(20).plus(Duration.ofMinutes(10)));
        assertThat(plane.price()).isEqualTo(Money.cash(1_164_000));
        assertThat(plane.pendingRequest()).isEmpty();
        assertThat(plane.requests()).singleElement().satisfies(r -> {
            assertThat(r.requestId()).isEqualTo(purchase);
            assertThat(r.purpose()).isEqualTo(RequestPurpose.PURCHASE);
            assertThat(r.state()).isEqualTo(RequestState.PAID);
            assertThat(r.amount()).isEqualTo(Money.cash(1_164_000));
        });
        List<?> events = plane.pullDomainEvents();
        assertThat(events).hasSize(2);
        assertThat(events.get(0)).isInstanceOfSatisfying(AircraftOrdered.class, e -> {
            assertThat(e.aircraftId()).isEqualTo(aircraftId);
            assertThat(e.price()).isEqualTo(Money.cash(1_164_000));
            assertThat(e.requestId()).isEqualTo(request);
        });
        assertThat(events.get(1)).isInstanceOfSatisfying(AircraftDeliveryScheduled.class,
                e -> assertThat(e.deliveryDueAt()).isEqualTo(T0.plusSeconds(20).plus(Duration.ofMinutes(10))));
        // the existing delivery rule takes it from here
        assertThat(plane.deliver(T0.plusSeconds(20).plus(Duration.ofMinutes(10)))).isTrue();
    }
}
