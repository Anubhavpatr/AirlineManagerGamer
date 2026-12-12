package com.airlinemanager.fleet.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.event.AircraftAssigned;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled;
import com.airlinemanager.fleet.domain.event.AircraftOrderCancelled;
import com.airlinemanager.fleet.domain.event.AircraftOrdered;
import com.airlinemanager.fleet.domain.event.AircraftPaymentRequested;
import com.airlinemanager.fleet.domain.event.AircraftRefundRequested;
import com.airlinemanager.fleet.domain.event.AircraftUnassigned;
import com.airlinemanager.fleet.domain.event.CabinConfigured;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckCompleted;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRejected;
import com.airlinemanager.fleet.domain.event.MaintenanceCheckRequested;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.AircraftWornOutException;
import com.airlinemanager.fleet.domain.exception.CheckNotNeededException;
import com.airlinemanager.fleet.domain.exception.InvalidCabinException;
import com.airlinemanager.fleet.domain.exception.OutOfRangeException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.RouteNotActiveException;
import com.airlinemanager.fleet.domain.exception.RunwayTooShortException;
import com.airlinemanager.fleet.domain.exception.WeeklyHoursExceededException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftId;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.GameClock;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.OwnedRoute;
import com.airlinemanager.fleet.domain.model.PaymentOutcome;
import com.airlinemanager.fleet.domain.model.Registration;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RequestState;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.PLAYER;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static com.airlinemanager.fleet.domain.Fixtures.delivered;
import static com.airlinemanager.fleet.domain.Fixtures.ordered;
import static com.airlinemanager.fleet.domain.Fixtures.route;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AircraftTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);

    /** At speed 60, one real hour is 60 game hours; one game week is 168 real minutes. */
    static Instant afterGameHours(long gameHours) {
        return T0.plus(Duration.ofMinutes(gameHours));
    }

    @Nested
    class Ordering {

        @Test
        void orderWaitsForPaymentAndAsksTheWallet() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = Aircraft.order(AircraftId.newId(), PLAYER, SMALL, new CabinLayout(30, 6, 0),
                    new Registration("AM-7Q3K"), purchase, T0);

            assertThat(aircraft.status()).isEqualTo(AircraftStatus.PENDING_PAYMENT);
            assertThat(aircraft.price()).isEqualTo(Money.cash(1_200_000));
            assertThat(aircraft.model()).isEqualTo(SMALL.snapshot());
            assertThat(aircraft.pendingCheck()).isEmpty();
            assertThat(aircraft.purchaseRequest().requestId()).isEqualTo(purchase);
            List<DomainEvent> events = aircraft.pullDomainEvents();
            assertThat(events).hasSize(2);
            AircraftOrdered ordered = (AircraftOrdered) events.get(0);
            assertThat(ordered.modelId()).isEqualTo(SMALL.id());
            assertThat(ordered.price()).isEqualTo(Money.cash(1_200_000));
            assertThat(ordered.requestId()).isEqualTo(purchase);
            AircraftPaymentRequested payment = (AircraftPaymentRequested) events.get(1);
            assertThat(payment.requestId()).isEqualTo(purchase);
            assertThat(payment.amount()).isEqualTo(Money.cash(1_200_000));
        }

        @Test
        void cabinMustFitTheModel() {
            // 48 units, max 8 Business, no First
            order(new CabinLayout(48, 0, 0));
            order(new CabinLayout(32, 8, 0));
            assertThatThrownBy(() -> order(new CabinLayout(49, 0, 0))).isInstanceOf(InvalidCabinException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.invalid_cabin");
            assertThatThrownBy(() -> order(new CabinLayout(33, 8, 0))).isInstanceOf(InvalidCabinException.class);
            assertThatThrownBy(() -> order(new CabinLayout(0, 9, 0))).isInstanceOf(InvalidCabinException.class);
            assertThatThrownBy(() -> order(new CabinLayout(10, 0, 1))).isInstanceOf(InvalidCabinException.class);
        }

        @Test
        void cabinWeightsAreOneTwoThree() {
            // LONG: 280 units, max 48 J, 20 F
            Aircraft.order(AircraftId.newId(), PLAYER, LONG, new CabinLayout(184, 48, 0), new Registration("AM-AAAA"),
                    RequestId.newId(), T0);
            Aircraft.order(AircraftId.newId(), PLAYER, LONG, new CabinLayout(124, 48, 20), new Registration("AM-AAAB"),
                    RequestId.newId(), T0);
            assertThatThrownBy(() -> Aircraft.order(AircraftId.newId(), PLAYER, LONG, new CabinLayout(125, 48, 20),
                    new Registration("AM-AAAC"), RequestId.newId(), T0)).isInstanceOf(InvalidCabinException.class);
        }

        private void order(CabinLayout cabin) {
            Aircraft.order(AircraftId.newId(), PLAYER, SMALL, cabin, new Registration("AM-0000"), RequestId.newId(), T0);
        }
    }

    @Nested
    class PurchaseSaga {

        @Test
        void debitSchedulesTheDeliveryOnce() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = ordered(SMALL, purchase);

            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plusSeconds(1)))
                    .isEqualTo(PaymentOutcome.DELIVERY_SCHEDULED);
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
            assertThat(aircraft.deliveryDueAt()).contains(T0.plusSeconds(1).plus(Duration.ofMinutes(10)));
            assertThat(aircraft.deliveredAt()).isEmpty();
            assertThat(aircraft.purchaseRequest().state()).isEqualTo(RequestState.PAID);
            AircraftDeliveryScheduled scheduled = (AircraftDeliveryScheduled) aircraft.pullDomainEvents().get(0);
            assertThat(scheduled.registration()).isEqualTo(new Registration("AM-7Q3K"));
            assertThat(scheduled.modelId()).isEqualTo(SMALL.id());
            assertThat(scheduled.deliveryDueAt()).isEqualTo(T0.plusSeconds(1).plus(Duration.ofMinutes(10)));

            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plusSeconds(2))).isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.rejectPayment(purchase, new CancelReason("wallet.insufficient_funds"), T0))
                    .isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void rejectionCancelsOnce() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = ordered(SMALL, purchase);

            assertThat(aircraft.rejectPayment(purchase, new CancelReason("wallet.insufficient_funds"), T0))
                    .isEqualTo(PaymentOutcome.ORDER_CANCELLED);
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.CANCELLED);
            assertThat(aircraft.cancelReason()).contains(new CancelReason("wallet.insufficient_funds"));
            assertThat(aircraft.pullDomainEvents()).singleElement().isInstanceOf(AircraftOrderCancelled.class);

            assertThat(aircraft.rejectPayment(purchase, new CancelReason("wallet.insufficient_funds"), T0))
                    .isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0)).isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void foreignRequestIdIsRejected() {
            Aircraft aircraft = ordered(SMALL, RequestId.newId());
            assertThatThrownBy(() -> aircraft.confirmPayment(RequestId.newId(), DeliveryTimes.DEFAULT, T0))
                    .isInstanceOf(InvariantViolationException.class)
                    .hasFieldOrPropertyWithValue("code", Aircraft.REQUEST_MISMATCH);
        }

        @Test
        void timeoutCancelsAndALatePaymentIsRefundedOnce() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = ordered(SMALL, purchase);

            assertThat(aircraft.expireOverduePayment(T0.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
            assertThat(aircraft.expireOverduePayment(T0.plus(TIMEOUT), TIMEOUT)).isTrue();
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.CANCELLED);
            assertThat(aircraft.cancelReason()).contains(CancelReason.TIMEOUT);
            assertThat(aircraft.purchaseRequest().state()).isEqualTo(RequestState.EXPIRED);
            AircraftOrderCancelled cancelled = (AircraftOrderCancelled) aircraft.pullDomainEvents().get(0);
            assertThat(cancelled.reason().code()).isEqualTo("fleet.payment_timeout");
            assertThat(aircraft.expireOverduePayment(T0.plus(TIMEOUT.multipliedBy(2)), TIMEOUT)).isFalse();

            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plus(TIMEOUT).plusSeconds(5)))
                    .isEqualTo(PaymentOutcome.REFUND_REQUESTED);
            AircraftRefundRequested refund = (AircraftRefundRequested) aircraft.pullDomainEvents().get(0);
            assertThat(refund.amount()).isEqualTo(Money.cash(1_200_000));
            assertThat(refund.refundRequestId()).isNotEqualTo(purchase);
            assertThat(refund.paidRequestId()).isEqualTo(purchase);
            assertThat(aircraft.purchaseRequest().refundRequestId()).isEqualTo(refund.refundRequestId());
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.CANCELLED);

            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plus(TIMEOUT).plusSeconds(9)))
                    .isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void pendingOrCancelledAircraftCannotDoAnything() {
            Aircraft pending = ordered(SMALL, RequestId.newId());
            assertThatThrownBy(() -> pending.assignTo(route(350, 8, 8), 1, CLOCK, T0))
                    .isInstanceOf(AircraftNotInServiceException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.aircraft_not_in_service");
            assertThatThrownBy(() -> pending.configureCabin(new CabinLayout(40, 0, 0), T0))
                    .isInstanceOf(AircraftNotInServiceException.class);
            assertThatThrownBy(() -> pending.requestCheck(CheckType.A, Money.cash(1), RequestId.newId(), CLOCK, T0))
                    .isInstanceOf(AircraftNotInServiceException.class);
            assertThat(pending.wearPercent(CLOCK, T0.plus(Duration.ofDays(9)))).isZero();
            assertThat(pending.unassign(UnassignReason.PLAYER, CLOCK, T0)).isFalse();
        }
    }

    @Nested
    class Assigning {

        @Test
        void assignsWithinRangeRunwayAndWeek() {
            Aircraft aircraft = delivered(SMALL);
            OwnedRoute route = route(350, 8, 9);

            assertThat(aircraft.assignTo(route, 49, CLOCK, T0)).isTrue();

            assertThat(aircraft.assignment()).hasValueSatisfying(a -> {
                assertThat(a.routeId()).isEqualTo(route.id());
                assertThat(a.weeklyRotations()).isEqualTo(49);
                assertThat(a.roundTrip().minutes()).isEqualTo(202); // 2 × (ceil(350·60/520)=41 + 60)
            });
            AircraftAssigned assigned = (AircraftAssigned) aircraft.pullDomainEvents().get(0);
            assertThat(assigned.routeId()).isEqualTo(route.id());
            assertThat(assigned.weeklyRotations()).isEqualTo(49);
        }

        @Test
        void rangeBoundary() {
            delivered(SMALL).assignTo(route(1600, 8, 8), 1, CLOCK, T0);
            assertThatThrownBy(() -> delivered(SMALL).assignTo(route(1601, 8, 8), 1, CLOCK, T0))
                    .isInstanceOf(OutOfRangeException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.out_of_range");
        }

        @Test
        void runwayBoundaryUsesTheShorterEnd() {
            delivered(LONG).assignTo(route(1000, 8, 10), 1, CLOCK, T0);
            delivered(LONG).assignTo(route(1000, 10, 8), 1, CLOCK, T0);
            assertThatThrownBy(() -> delivered(LONG).assignTo(route(1000, 7, 10), 1, CLOCK, T0))
                    .isInstanceOf(RunwayTooShortException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.runway_too_short");
            assertThatThrownBy(() -> delivered(LONG).assignTo(route(1000, 10, 7), 1, CLOCK, T0))
                    .isInstanceOf(RunwayTooShortException.class);
        }

        @Test
        void weeklyBudgetBoundary() {
            // 1,600 km at 520 km/h: legs of 185 min, round trip 490 min, 20 fit into 10,080.
            delivered(SMALL).assignTo(route(1600, 8, 8), 20, CLOCK, T0);
            assertThatThrownBy(() -> delivered(SMALL).assignTo(route(1600, 8, 8), 21, CLOCK, T0))
                    .isInstanceOf(WeeklyHoursExceededException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.weekly_hours_exceeded");
            assertThatThrownBy(() -> delivered(SMALL).assignTo(route(1600, 8, 8), 0, CLOCK, T0))
                    .isInstanceOf(WeeklyHoursExceededException.class);
        }

        @Test
        void routeMustBeTheOwnersActiveRoute() {
            Aircraft aircraft = delivered(SMALL);
            assertThatThrownBy(() -> aircraft.assignTo(route(OTHER_PLAYER, 350, 8, 8), 1, CLOCK, T0))
                    .isInstanceOf(RouteNotActiveException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.route_not_active");
            assertThatThrownBy(() -> aircraft.assignTo(route(350, 8, 8).closed(), 1, CLOCK, T0))
                    .isInstanceOf(RouteNotActiveException.class);
        }

        @Test
        void reassignPublishesUnassignedThenAssigned() {
            Aircraft aircraft = delivered(SMALL);
            OwnedRoute first = route(350, 8, 8);
            OwnedRoute second = route(500, 8, 8);
            aircraft.assignTo(first, 10, CLOCK, T0);
            aircraft.pullDomainEvents();

            assertThat(aircraft.assignTo(first, 10, CLOCK, T0.plusSeconds(5))).isFalse();
            assertThat(aircraft.pullDomainEvents()).isEmpty();

            assertThat(aircraft.assignTo(second, 12, CLOCK, T0.plusSeconds(10))).isTrue();
            List<DomainEvent> events = aircraft.pullDomainEvents();
            assertThat(events).hasSize(2);
            AircraftUnassigned unassigned = (AircraftUnassigned) events.get(0);
            assertThat(unassigned.routeId()).isEqualTo(first.id());
            assertThat(unassigned.reason()).isEqualTo(UnassignReason.PLAYER);
            assertThat(((AircraftAssigned) events.get(1)).routeId()).isEqualTo(second.id());
            // The relay orders by (occurredAt, random eventId): Unassigned must be strictly earlier,
            // at a precision Postgres keeps (microseconds).
            assertThat(events.get(1).occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS))
                    .isAfter(events.get(0).occurredAt().truncatedTo(java.time.temporal.ChronoUnit.MICROS));

            // Same route, other rotation count: a reassignment too.
            aircraft.assignTo(second, 5, CLOCK, T0.plusSeconds(20));
            assertThat(aircraft.pullDomainEvents()).extracting(e -> e.getClass().getSimpleName())
                    .containsExactly("AircraftUnassigned", "AircraftAssigned");
        }

        @Test
        void unassignOnlyWhenAssigned() {
            Aircraft aircraft = delivered(SMALL);
            assertThat(aircraft.unassign(UnassignReason.PLAYER, CLOCK, T0)).isFalse();
            OwnedRoute route = route(350, 8, 8);
            aircraft.assignTo(route, 10, CLOCK, T0);
            aircraft.pullDomainEvents();

            assertThat(aircraft.unassign(UnassignReason.PLAYER, CLOCK, T0.plusSeconds(1))).isTrue();
            assertThat(aircraft.assignment()).isEmpty();
            AircraftUnassigned event = (AircraftUnassigned) aircraft.pullDomainEvents().get(0);
            assertThat(event.routeId()).isEqualTo(route.id());
            assertThat(event.reason()).isEqualTo(UnassignReason.PLAYER);
        }

        @Test
        void closedRouteUnassignsOnlyItsAircraft() {
            Aircraft aircraft = delivered(SMALL);
            OwnedRoute route = route(350, 8, 8);
            aircraft.assignTo(route, 10, CLOCK, T0);
            aircraft.pullDomainEvents();

            assertThat(aircraft.unassignFromClosedRoute(route(350, 8, 8).id(), CLOCK, T0)).isFalse();
            assertThat(aircraft.unassignFromClosedRoute(route.id(), CLOCK, T0)).isTrue();
            assertThat(((AircraftUnassigned) aircraft.pullDomainEvents().get(0)).reason())
                    .isEqualTo(UnassignReason.ROUTE_CLOSED);
            assertThat(aircraft.unassignFromClosedRoute(route.id(), CLOCK, T0)).isFalse();
        }

        @Test
        void cabinChangesOnlyWhileUnassigned() {
            Aircraft aircraft = delivered(SMALL);
            aircraft.configureCabin(new CabinLayout(48, 0, 0), T0);
            assertThat(aircraft.cabin()).isEqualTo(new CabinLayout(48, 0, 0));
            assertThat(aircraft.pullDomainEvents()).singleElement().isInstanceOf(CabinConfigured.class);
            aircraft.configureCabin(new CabinLayout(48, 0, 0), T0);
            assertThat(aircraft.pullDomainEvents()).isEmpty();
            assertThatThrownBy(() -> aircraft.configureCabin(new CabinLayout(48, 1, 0), T0))
                    .isInstanceOf(InvalidCabinException.class);

            aircraft.assignTo(route(350, 8, 8), 10, CLOCK, T0);
            assertThatThrownBy(() -> aircraft.configureCabin(new CabinLayout(40, 0, 0), T0))
                    .isInstanceOf(AircraftAssignedException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.aircraft_assigned");
        }
    }

    @Nested
    class WearAndChecks {

        /** 49 rotations of 202 min = 9,898 flown minutes per game week. */
        Aircraft flying() {
            Aircraft aircraft = delivered(SMALL);
            aircraft.assignTo(route(350, 8, 8), 49, CLOCK, T0);
            aircraft.pullDomainEvents();
            return aircraft;
        }

        @Test
        void wearGrowsOnlyWhileAssigned() {
            Aircraft idle = delivered(SMALL);
            assertThat(idle.wearPercent(CLOCK, afterGameHours(1000))).isZero();

            Aircraft aircraft = flying();
            assertThat(aircraft.wearPercent(CLOCK, T0)).isZero();
            // One game week: 9,898 min × 0.10 %/h = 16.49 %
            assertThat(aircraft.wearBasisPoints(CLOCK, afterGameHours(168))).isEqualTo(9898L * 10 / 60);
            assertThat(aircraft.wearPercent(CLOCK, afterGameHours(168))).isEqualTo(16);

            aircraft.unassign(UnassignReason.PLAYER, CLOCK, afterGameHours(168));
            assertThat(aircraft.wearPercent(CLOCK, afterGameHours(336))).isEqualTo(16); // banked, no more flying
        }

        @Test
        void noGameTimePassesBeforeTheClockIsKnown() {
            Aircraft aircraft = flying();
            assertThat(aircraft.wearPercent(GameClock.notStarted(), afterGameHours(1000))).isZero();
            assertThat(aircraft.ageBand(GameClock.notStarted(), afterGameHours(100_000))).isEqualTo(1);
        }

        @Test
        void olderAircraftWearFasterAndWearIsCapped() {
            Aircraft aircraft = delivered(SMALL);
            // Age band: one per 30 game days (720 game hours = 12 real hours at speed 60).
            assertThat(aircraft.ageBand(CLOCK, afterGameHours(719))).isEqualTo(1);
            assertThat(aircraft.ageBand(CLOCK, afterGameHours(720))).isEqualTo(2);
            assertThat(aircraft.ageBand(CLOCK, afterGameHours(4 * 720))).isEqualTo(5);
            assertThat(aircraft.ageBand(CLOCK, afterGameHours(40 * 720))).isEqualTo(5);

            // Assigned at day 60 (band 3, 0.15 %/h): one week flown later = 9,898 × 15 / 60 bp.
            Instant day60 = afterGameHours(2 * 720);
            aircraft.assignTo(route(350, 8, 8), 49, CLOCK, day60);
            assertThat(aircraft.wearBasisPoints(CLOCK, day60.plus(Duration.ofMinutes(168))))
                    .isEqualTo(9898L * 15 / 60);
            assertThat(aircraft.wearPercent(CLOCK, day60.plus(Duration.ofMinutes(168 * 20)))).isEqualTo(100);
        }

        @Test
        void wornOutAircraftCannotBeAssignedAndLosesItsRoute() {
            Aircraft aircraft = flying();
            // At 719 game hours: 42,361 flown min × 0.10 %/h = 70 %. At 720 (day 30) the age band
            // becomes 2 and the same hours count at 0.12 %/h: 84 %.
            Instant before = afterGameHours(719);
            assertThat(aircraft.wearPercent(CLOCK, before)).isEqualTo(70);
            assertThat(aircraft.unassignIfWornOut(CLOCK, before)).isFalse();
            Instant worn = afterGameHours(720);
            assertThat(aircraft.wearPercent(CLOCK, worn)).isEqualTo(84);
            assertThat(aircraft.isWornOut(CLOCK, worn)).isTrue();

            assertThatThrownBy(() -> aircraft.assignTo(route(350, 8, 8), 1, CLOCK, worn))
                    .isInstanceOf(AircraftWornOutException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.aircraft_worn_out");
            assertThat(aircraft.unassignIfWornOut(CLOCK, worn)).isTrue();
            assertThat(((AircraftUnassigned) aircraft.pullDomainEvents().get(0)).reason())
                    .isEqualTo(UnassignReason.WORN_OUT);
            assertThat(aircraft.unassignIfWornOut(CLOCK, worn)).isFalse();
        }

        @Test
        void checkOnlyAboveTenPercent() {
            Aircraft aircraft = flying();
            // 10 % = 1,000 bp = 6,000 flown minutes; one week = 9,898 → 10 % after 101.85 game hours.
            Instant atTen = afterGameHours(102 - 1); // 9,898 × 6,060 / 10,080 = 5,950 min → 9.9 %
            assertThatThrownBy(() -> aircraft.requestCheck(CheckType.A, Money.cash(18_000), RequestId.newId(), CLOCK,
                    atTen)).isInstanceOf(CheckNotNeededException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.check_not_needed");
            aircraft.requestCheck(CheckType.A, Money.cash(18_000), RequestId.newId(), CLOCK, afterGameHours(110));
            assertThat(aircraft.pendingCheck()).contains(CheckType.A);
        }

        @Test
        void oneMoneyRequestAtATime() {
            Aircraft aircraft = flying();
            Instant now = afterGameHours(168);
            aircraft.requestCheck(CheckType.A, Money.cash(18_000), RequestId.newId(), CLOCK, now);
            MaintenanceCheckRequested requested = (MaintenanceCheckRequested) aircraft.pullDomainEvents().get(0);
            assertThat(requested.check()).isEqualTo(CheckType.A);
            assertThat(requested.cost()).isEqualTo(Money.cash(18_000));

            assertThatThrownBy(() -> aircraft.requestCheck(CheckType.D, Money.cash(120_000), RequestId.newId(), CLOCK,
                    now)).isInstanceOf(PaymentPendingException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.payment_pending");
        }

        @Test
        void checkAResetsWearButNotAge() {
            Aircraft aircraft = flying();
            Instant day40 = afterGameHours(40 * 24);
            RequestId check = RequestId.newId();
            aircraft.requestCheck(CheckType.A, Money.cash(18_000), check, CLOCK, day40);
            assertThat(aircraft.wearPercent(CLOCK, day40)).isPositive(); // keeps flying while pending
            aircraft.pullDomainEvents();

            assertThat(aircraft.confirmPayment(check, DeliveryTimes.DEFAULT, day40)).isEqualTo(PaymentOutcome.CHECK_COMPLETED);

            assertThat(aircraft.wearPercent(CLOCK, day40)).isZero();
            assertThat(aircraft.ageBand(CLOCK, day40)).isEqualTo(2);
            assertThat(aircraft.assignment()).isPresent();
            assertThat(aircraft.pendingCheck()).isEmpty();
            assertThat(((MaintenanceCheckCompleted) aircraft.pullDomainEvents().get(0)).check()).isEqualTo(CheckType.A);
            assertThat(aircraft.confirmPayment(check, DeliveryTimes.DEFAULT, day40)).isEqualTo(PaymentOutcome.NO_CHANGE);
            // Flying again after the check.
            assertThat(aircraft.wearPercent(CLOCK, day40.plus(Duration.ofMinutes(168)))).isEqualTo(9898 * 12 / 6000);
        }

        @Test
        void checkDResetsWearAndAge() {
            Aircraft aircraft = flying();
            Instant day40 = afterGameHours(40 * 24);
            RequestId check = RequestId.newId();
            aircraft.requestCheck(CheckType.D, Money.cash(120_000), check, CLOCK, day40);

            aircraft.confirmPayment(check, DeliveryTimes.DEFAULT, day40);

            assertThat(aircraft.wearPercent(CLOCK, day40)).isZero();
            assertThat(aircraft.ageBand(CLOCK, day40)).isEqualTo(1);
            assertThat(aircraft.wear().lastCheckAt()).isEqualTo(day40);
        }

        @Test
        void rejectedOrTimedOutCheckIsDroppedAndALatePaymentRefunded() {
            Aircraft aircraft = flying();
            Instant now = afterGameHours(168);
            RequestId first = RequestId.newId();
            aircraft.requestCheck(CheckType.A, Money.cash(18_000), first, CLOCK, now);
            aircraft.pullDomainEvents();

            assertThat(aircraft.rejectPayment(first, new CancelReason("wallet.insufficient_funds"), now))
                    .isEqualTo(PaymentOutcome.CHECK_REJECTED);
            MaintenanceCheckRejected rejected = (MaintenanceCheckRejected) aircraft.pullDomainEvents().get(0);
            assertThat(rejected.check()).isEqualTo(CheckType.A);
            assertThat(aircraft.pendingCheck()).isEmpty();
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_SERVICE);

            RequestId second = RequestId.newId();
            aircraft.requestCheck(CheckType.D, Money.cash(120_000), second, CLOCK, now);
            assertThat(aircraft.expireOverduePayment(now.plus(TIMEOUT), TIMEOUT)).isTrue();
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_SERVICE);
            assertThat(aircraft.pendingCheck()).isEmpty();
            aircraft.pullDomainEvents();

            assertThat(aircraft.confirmPayment(second, DeliveryTimes.DEFAULT, now.plus(TIMEOUT))).isEqualTo(PaymentOutcome.REFUND_REQUESTED);
            AircraftRefundRequested refund = (AircraftRefundRequested) aircraft.pullDomainEvents().get(0);
            assertThat(refund.amount()).isEqualTo(Money.cash(120_000));
            assertThat(aircraft.wearPercent(CLOCK, now)).isPositive(); // a refunded check did nothing
            assertThat(aircraft.confirmPayment(second, DeliveryTimes.DEFAULT, now.plus(TIMEOUT))).isEqualTo(PaymentOutcome.NO_CHANGE);
        }
    }
}
