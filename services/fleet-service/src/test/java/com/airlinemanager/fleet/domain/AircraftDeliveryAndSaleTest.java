package com.airlinemanager.fleet.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.fleet.domain.event.AircraftDelivered;
import com.airlinemanager.fleet.domain.event.AircraftSaleCreditRequested;
import com.airlinemanager.fleet.domain.event.AircraftSold;
import com.airlinemanager.fleet.domain.exception.AircraftAssignedException;
import com.airlinemanager.fleet.domain.exception.AircraftNotInServiceException;
import com.airlinemanager.fleet.domain.exception.PaymentPendingException;
import com.airlinemanager.fleet.domain.exception.SaleValueChangedException;
import com.airlinemanager.fleet.domain.model.Aircraft;
import com.airlinemanager.fleet.domain.model.AircraftStatus;
import com.airlinemanager.fleet.domain.model.CabinLayout;
import com.airlinemanager.fleet.domain.model.CancelReason;
import com.airlinemanager.fleet.domain.model.CheckType;
import com.airlinemanager.fleet.domain.model.DeliveryTimes;
import com.airlinemanager.fleet.domain.model.Money;
import com.airlinemanager.fleet.domain.model.MoneyRequest;
import com.airlinemanager.fleet.domain.model.PaymentOutcome;
import com.airlinemanager.fleet.domain.model.RequestId;
import com.airlinemanager.fleet.domain.model.RequestPurpose;
import com.airlinemanager.fleet.domain.model.RequestState;
import com.airlinemanager.fleet.domain.model.RunwayCategory;
import com.airlinemanager.fleet.domain.model.SaleQuote;
import com.airlinemanager.fleet.domain.model.SaleRules;
import com.airlinemanager.fleet.domain.model.UnassignReason;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.fleet.domain.Fixtures.CLOCK;
import static com.airlinemanager.fleet.domain.Fixtures.LONG;
import static com.airlinemanager.fleet.domain.Fixtures.SMALL;
import static com.airlinemanager.fleet.domain.Fixtures.T0;
import static com.airlinemanager.fleet.domain.Fixtures.delivered;
import static com.airlinemanager.fleet.domain.Fixtures.inDelivery;
import static com.airlinemanager.fleet.domain.Fixtures.ordered;
import static com.airlinemanager.fleet.domain.Fixtures.route;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 6 (ADR 0020): the delivery delay and selling an aircraft. */
class AircraftDeliveryAndSaleTest {

    static final Duration TEN_MINUTES = Duration.ofMinutes(10);

    /** Speed 60: one real minute is one game hour. */
    static Instant afterGameHours(long gameHours) {
        return T0.plus(Duration.ofMinutes(gameHours));
    }

    /** 30 game days, one age band, at speed 60. */
    static Instant afterGameDays(long gameDays) {
        return afterGameHours(gameDays * 24);
    }

    @Nested
    class DeliveryTimesByCategory {

        @Test
        void defaultsAreTenThirtyAndSixtyMinutes() {
            DeliveryTimes times = DeliveryTimes.DEFAULT;
            for (int c = 1; c <= 4; c++) {
                assertThat(times.durationFor(new RunwayCategory(c))).isEqualTo(Duration.ofMinutes(10));
            }
            for (int c = 5; c <= 7; c++) {
                assertThat(times.durationFor(new RunwayCategory(c))).isEqualTo(Duration.ofMinutes(30));
            }
            for (int c = 8; c <= 10; c++) {
                assertThat(times.durationFor(new RunwayCategory(c))).isEqualTo(Duration.ofMinutes(60));
            }
        }

        @Test
        void negativeTimesAreRejectedAndZeroIsAllowed() {
            assertThatThrownBy(() -> new DeliveryTimes(Duration.ofSeconds(-1), Duration.ZERO, Duration.ZERO))
                    .isInstanceOf(InvariantViolationException.class)
                    .hasFieldOrPropertyWithValue("code", DeliveryTimes.INVALID);
            assertThat(new DeliveryTimes(Duration.ZERO, Duration.ZERO, Duration.ZERO).durationFor(new RunwayCategory(9)))
                    .isZero();
        }
    }

    @Nested
    class StateMachine {

        @Test
        void paidPurchaseWaitsForItsCategorysDeliveryTime() {
            RequestId purchase = RequestId.newId();
            Aircraft heavy = ordered(LONG, purchase); // category 8

            assertThat(heavy.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0))
                    .isEqualTo(PaymentOutcome.DELIVERY_SCHEDULED);

            assertThat(heavy.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
            assertThat(heavy.deliveryDueAt()).contains(T0.plus(Duration.ofMinutes(60)));
        }

        @Test
        void theAnnouncedDeliveryTimeIsTheStoredOneInMicroseconds() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = ordered(SMALL, purchase);
            aircraft.pullDomainEvents();

            aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plusNanos(136_507)); // Linux clocks have nanoseconds

            Instant due = T0.plusNanos(136_000).plus(TEN_MINUTES);
            assertThat(aircraft.deliveryDueAt()).contains(due);
            assertThat(aircraft.pullDomainEvents()).singleElement().isInstanceOfSatisfying(
                    com.airlinemanager.fleet.domain.event.AircraftDeliveryScheduled.class,
                    e -> assertThat(e.deliveryDueAt()).isEqualTo(due));
        }

        @Test
        void deliveryHappensOnceAtOrAfterTheDueTimeAndStartsTheWearClockThere() {
            Aircraft aircraft = inDelivery(SMALL);
            Instant due = T0.plus(TEN_MINUTES);

            assertThat(aircraft.isDeliveryDue(due.minusMillis(1))).isFalse();
            assertThat(aircraft.deliver(due.minusMillis(1))).isFalse(); // domain re-check: not yet
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
            assertThat(aircraft.pullDomainEvents()).isEmpty();

            Instant arrived = due.plusSeconds(7);
            assertThat(aircraft.deliver(arrived)).isTrue();

            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_SERVICE);
            assertThat(aircraft.deliveredAt()).contains(arrived);
            assertThat(aircraft.deliveryDueAt()).isEmpty();
            assertThat(aircraft.wear().ageStartedAt()).isEqualTo(arrived);
            assertThat(aircraft.wear().segmentStartedAt()).isEqualTo(arrived);
            AircraftDelivered delivered = (AircraftDelivered) aircraft.pullDomainEvents().get(0);
            assertThat(delivered.occurredAt()).isEqualTo(arrived);
            assertThat(delivered.modelName()).isEqualTo("Kestrel 40");
            assertThat(delivered.cabin()).isEqualTo(new CabinLayout(30, 6, 0));

            assertThat(aircraft.deliver(arrived.plusSeconds(1))).isFalse(); // already delivered
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void onlyAnAircraftInDeliveryCanBeDelivered() {
            assertThat(ordered(SMALL, RequestId.newId()).deliver(T0.plus(Duration.ofDays(1)))).isFalse();
            assertThat(delivered(SMALL).deliver(T0.plus(Duration.ofDays(1)))).isFalse();
        }

        @Test
        void anAircraftInDeliveryCannotBeAssignedReconfiguredCheckedOrSold() {
            Aircraft aircraft = inDelivery(SMALL);
            Instant now = T0.plusSeconds(1);

            assertNotInService(() -> aircraft.assignTo(route(350, 8, 8), 1, CLOCK, now));
            assertNotInService(() -> aircraft.configureCabin(new CabinLayout(48, 0, 0), now));
            assertNotInService(() -> aircraft.requestCheck(CheckType.A, Money.cash(18_000), RequestId.newId(), CLOCK,
                    now));
            assertNotInService(() -> aircraft.sell(0, RequestId.newId(), CLOCK, now));
            assertNotInService(() -> aircraft.saleValue(CLOCK, now));
            assertThat(aircraft.wearPercent(CLOCK, now)).isZero();
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void anAircraftInDeliveryKeepsItsPaidPurchaseAndIgnoresLateAnswers() {
            RequestId purchase = RequestId.newId();
            Aircraft aircraft = ordered(SMALL, purchase);
            aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0);
            aircraft.pullDomainEvents();

            assertThat(aircraft.confirmPayment(purchase, DeliveryTimes.DEFAULT, T0.plusSeconds(1)))
                    .isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.rejectPayment(purchase, new CancelReason("wallet.insufficient_funds"), T0))
                    .isEqualTo(PaymentOutcome.NO_CHANGE);
            assertThat(aircraft.expireOverduePayment(T0.plus(Duration.ofHours(1)), TEN_MINUTES)).isFalse();
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_DELIVERY);
            assertThat(aircraft.purchaseRequest().state()).isEqualTo(RequestState.PAID);
        }

        @Test
        void aSoldAircraftIsFinal() {
            Aircraft aircraft = delivered(SMALL);
            aircraft.sell(0, RequestId.newId(), CLOCK, T0);
            aircraft.pullDomainEvents();

            assertThat(aircraft.status()).isEqualTo(AircraftStatus.SOLD);
            assertThat(aircraft.soldAt()).contains(T0);
            assertNotInService(() -> aircraft.sell(0, RequestId.newId(), CLOCK, T0));
            assertNotInService(() -> aircraft.assignTo(route(350, 8, 8), 1, CLOCK, T0));
            assertNotInService(() -> aircraft.configureCabin(new CabinLayout(48, 0, 0), T0));
            assertThat(aircraft.deliver(T0.plus(Duration.ofDays(1)))).isFalse();
            assertThat(aircraft.unassign(UnassignReason.PLAYER, CLOCK, T0)).isFalse();
            assertThat(aircraft.hasOverduePayment(T0.plus(Duration.ofDays(1)), TEN_MINUTES)).isFalse();
            assertThat(aircraft.pullDomainEvents()).isEmpty();
        }

        @Test
        void restoreChecksTheNewStateInvariants() {
            Aircraft a = inDelivery(SMALL);
            assertThatThrownBy(() -> Aircraft.restore(a.id(), a.playerId(), a.model(), a.registration(), a.price(),
                    a.cabin(), AircraftStatus.IN_DELIVERY, null, a.wear(), a.requests(), null, a.orderedAt(), null,
                    null, null)).isInstanceOf(InvariantViolationException.class); // no due time
            assertThatThrownBy(() -> Aircraft.restore(a.id(), a.playerId(), a.model(), a.registration(), a.price(),
                    a.cabin(), AircraftStatus.SOLD, null, a.wear(), a.requests(), null, a.orderedAt(), T0, null, T0))
                    .isInstanceOf(InvariantViolationException.class); // sold without a sale request
            Aircraft restored = Aircraft.restore(a.id(), a.playerId(), a.model(), a.registration(), a.price(),
                    a.cabin(), a.status(), null, a.wear(), a.requests(), null, a.orderedAt(), null,
                    a.deliveryDueAt().orElseThrow(), null);
            assertThat(restored.deliveryDueAt()).isEqualTo(a.deliveryDueAt());
        }

        private void assertNotInService(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
            assertThatThrownBy(call).isInstanceOf(AircraftNotInServiceException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.aircraft_not_in_service");
        }
    }

    @Nested
    class SaleValue {

        @ParameterizedTest
        @CsvSource({
                // band, wear %, value of a 1,200,000 aircraft
                "1, 0, 960000",
                "2, 0, 840000",
                "3, 0, 720000",
                "4, 0, 600000",
                "5, 0, 480000",
                "1, 50, 720000",
                "3, 33, 601200",
                "5, 100, 240000",
        })
        void valueByAgeBandAndWear(int band, int wear, long value) {
            SaleQuote quote = SaleRules.quote(1_200_000, band, wear);
            assertThat(quote.value()).isEqualTo(value);
            assertThat(quote.partsValue()).isEqualTo(120_000);
            assertThat(quote.ageBand()).isEqualTo(band);
            assertThat(quote.wearPercent()).isEqualTo(wear);
        }

        @Test
        void theFactorsAreThoseOfTheBrief() {
            assertThat(List.of(1, 2, 3, 4, 5)).extracting(SaleRules::ageFactorPercent)
                    .containsExactly(80, 70, 60, 50, 40);
        }

        @Test
        void valuesAreFlooredToWholeUnits() {
            // 999,999 × 0.80 × (1 − 1/200) = 795,999.204 → 795,999
            assertThat(SaleRules.quote(999_999, 1, 1).value()).isEqualTo(795_999);
            assertThat(SaleRules.partsValue(999_999)).isEqualTo(99_999);
        }

        @Test
        void theValueIsNeverBelowThePartsValue() {
            for (long price : new long[]{1, 9, 10, 11, 99, 1_200_000, 29_000_000}) {
                for (int band = 1; band <= 5; band++) {
                    for (int wear = 0; wear <= 100; wear++) {
                        SaleQuote quote = SaleRules.quote(price, band, wear);
                        assertThat(quote.value()).isGreaterThanOrEqualTo(quote.partsValue());
                        assertThat(quote.partsValue()).isEqualTo(price / 10);
                    }
                }
            }
            // With the brief's factors the lowest value is 20 % of the price (band 5 at 100 % wear), so
            // the 10 % floor never binds today; it guards future factor changes (ADR 0020).
            assertThat(SaleRules.quote(1, 5, 100).value()).isZero();
            assertThat(SaleRules.quote(10, 5, 100)).isEqualTo(new SaleQuote(2, 1, 5, 100));
        }

        @Test
        void anAircraftIsValuedFromItsOwnPurchasePriceAgeAndWear() {
            Aircraft aircraft = delivered(SMALL);
            assertThat(aircraft.saleValue(CLOCK, T0)).isEqualTo(new SaleQuote(960_000, 120_000, 1, 0));

            // 30 game days later, never flown: band 2, no wear.
            assertThat(aircraft.saleValue(CLOCK, afterGameDays(30))).isEqualTo(new SaleQuote(840_000, 120_000, 2, 0));

            // Flying a game week at 49 rotations: 16 % wear, band 1 → 1.2 M × 0.8 × 0.92.
            Aircraft flying = delivered(SMALL);
            flying.assignTo(route(350, 8, 8), 49, CLOCK, T0);
            assertThat(flying.saleValue(CLOCK, afterGameHours(168)))
                    .isEqualTo(new SaleQuote(883_200, 120_000, 1, 16));
        }
    }

    @Nested
    class Selling {

        @Test
        void sellingRecordsASettledCreditAndPublishesSoldAndTheCredit() {
            Aircraft aircraft = delivered(SMALL);
            RequestId sale = RequestId.newId();

            SaleQuote sold = aircraft.sell(960_000, sale, CLOCK, T0.plusSeconds(1));

            assertThat(sold.value()).isEqualTo(960_000);
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.SOLD);
            assertThat(aircraft.deliveredAt()).contains(T0);
            MoneyRequest credit = aircraft.saleRequest().orElseThrow();
            assertThat(credit.purpose()).isEqualTo(RequestPurpose.SALE);
            assertThat(credit.purpose().walletReason()).isEqualTo("aircraft.sale");
            assertThat(credit.state()).isEqualTo(RequestState.PAID);
            assertThat(credit.amount()).isEqualTo(Money.cash(960_000));
            assertThat(aircraft.pendingRequest()).isEmpty();

            var events = aircraft.pullDomainEvents();
            assertThat(events).hasSize(2);
            AircraftSold soldEvent = (AircraftSold) events.get(0);
            assertThat(soldEvent.value()).isEqualTo(Money.cash(960_000));
            assertThat(soldEvent.requestId()).isEqualTo(sale);
            assertThat(soldEvent.modelId()).isEqualTo(SMALL.id());
            assertThat(soldEvent.registration()).isEqualTo(aircraft.registration());
            AircraftSaleCreditRequested creditEvent = (AircraftSaleCreditRequested) events.get(1);
            assertThat(creditEvent.requestId()).isEqualTo(sale);
            assertThat(creditEvent.amount()).isEqualTo(Money.cash(960_000));
        }

        @Test
        void thePriceGuardRefusesWhenTheValueFellBelowTheAcceptedOne() {
            Aircraft aircraft = delivered(SMALL);
            long quoted = aircraft.saleValue(CLOCK, afterGameDays(29)).value(); // still band 1

            assertThatThrownBy(() -> aircraft.sell(quoted, RequestId.newId(), CLOCK, afterGameDays(30)))
                    .isInstanceOf(SaleValueChangedException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.sale_value_changed");
            assertThat(aircraft.status()).isEqualTo(AircraftStatus.IN_SERVICE);
            assertThat(aircraft.saleRequest()).isEmpty();
            assertThat(aircraft.pullDomainEvents()).isEmpty();

            // Accepting the new quote sells; a lower minimum sells at the current value.
            long requoted = aircraft.saleValue(CLOCK, afterGameDays(30)).value();
            assertThat(aircraft.sell(requoted - 1, RequestId.newId(), CLOCK, afterGameDays(30)).value())
                    .isEqualTo(requoted);
        }

        @Test
        void anAssignedAircraftCannotBeSold() {
            Aircraft aircraft = delivered(SMALL);
            aircraft.assignTo(route(350, 8, 8), 10, CLOCK, T0);
            assertThat(aircraft.saleValue(CLOCK, T0).value()).isPositive(); // a quote is fine

            assertThatThrownBy(() -> aircraft.sell(0, RequestId.newId(), CLOCK, T0))
                    .isInstanceOf(AircraftAssignedException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.aircraft_assigned");
        }

        @Test
        void anAircraftWaitingForAPaymentCannotBeSold() {
            Aircraft aircraft = delivered(SMALL);
            aircraft.assignTo(route(350, 8, 8), 49, CLOCK, T0);
            aircraft.requestCheck(CheckType.A, Money.cash(18_000), RequestId.newId(), CLOCK, afterGameHours(168));
            aircraft.unassign(UnassignReason.PLAYER, CLOCK, afterGameHours(168));

            assertThatThrownBy(() -> aircraft.sell(0, RequestId.newId(), CLOCK, afterGameHours(168)))
                    .isInstanceOf(PaymentPendingException.class)
                    .hasFieldOrPropertyWithValue("code", "fleet.payment_pending");
        }

        @Test
        void aPendingOrCancelledAircraftCannotBeSold() {
            Aircraft pending = ordered(SMALL, RequestId.newId());
            assertThatThrownBy(() -> pending.sell(0, RequestId.newId(), CLOCK, T0))
                    .isInstanceOf(AircraftNotInServiceException.class);
            RequestId purchase = RequestId.newId();
            Aircraft cancelled = ordered(SMALL, purchase);
            cancelled.rejectPayment(purchase, new CancelReason("wallet.insufficient_funds"), T0);
            assertThatThrownBy(() -> cancelled.sell(0, RequestId.newId(), CLOCK, T0))
                    .isInstanceOf(AircraftNotInServiceException.class);
        }

        @Test
        void aNegativeMinimumIsInvalid() {
            Aircraft aircraft = delivered(SMALL);
            assertThatThrownBy(() -> aircraft.sell(-1, RequestId.newId(), CLOCK, T0))
                    .isInstanceOf(InvariantViolationException.class);
        }
    }
}
