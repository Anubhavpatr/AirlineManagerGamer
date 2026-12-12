package com.airlinemanager.network.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.exception.RouteNotActiveException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AirportPair;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PaymentOutcome;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.MarketSize;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteMarketSizes;
import com.airlinemanager.network.domain.model.RouteStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static com.airlinemanager.network.domain.Fixtures.DXB;
import static com.airlinemanager.network.domain.Fixtures.DXB_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.LHR;
import static com.airlinemanager.network.domain.Fixtures.LHR_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.ROUTE_PRICING;
import static com.airlinemanager.network.domain.Fixtures.SHJ;
import static com.airlinemanager.network.domain.Fixtures.T0;
import static com.airlinemanager.network.domain.Fixtures.pendingRoute;
import static com.airlinemanager.network.domain.Fixtures.player;
import static com.airlinemanager.network.domain.Fixtures.withSize;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CancelReason NO_FUNDS = new CancelReason(CancelReason.INSUFFICIENT_FUNDS);

    final PlayerId player = player();
    final RequestId debit = RequestId.newId();
    final Instant later = T0.plusSeconds(5);

    // --- request -----------------------------------------------------------------------------------

    @Test
    void requestWaitsForPaymentAndAsksTheWalletForTheDiscountedPrice() {
        RouteId id = RouteId.newId();
        HubId hub = HubId.newId();

        Route route = Route.request(id, player, hub, DXB, LHR, ROUTE_PRICING, 0, debit, T0, null);

        assertThat(route.status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
        long km = DXB.location().distanceKmTo(LHR.location());
        assertThat(km).isEqualTo(5_497);
        assertThat(route.distanceKm()).isEqualTo(km);
        assertThat(route.hubId()).contains(hub);
        assertThat(route.grossCost()).isEqualTo(Money.cash(50_000 + 100 * km));
        assertThat(route.discountPercent()).isEqualTo(70);
        assertThat(route.openingCost()).isEqualTo(Money.cash(599_700 - 419_790)); // 30 % of the gross
        assertThat(route.debitRequestId()).isEqualTo(debit);
        assertThat(route.requestedAt()).isEqualTo(T0);
        assertThat(route.openedAt()).isEmpty();
        assertThat(route.cancelReason()).isEmpty();
        assertThat(route.pair()).isEqualTo(AirportPair.of(new Iata("LHR"), new Iata("DXB")));

        List<DomainEvent> events = route.pullDomainEvents();
        assertThat(events).hasSize(2);
        RouteOpeningRequested requested = (RouteOpeningRequested) events.get(0);
        assertThat(requested.routeId()).isEqualTo(id);
        assertThat(requested.playerId()).isEqualTo(player);
        assertThat(requested.from()).isEqualTo(new Iata("DXB"));
        assertThat(requested.to()).isEqualTo(new Iata("LHR"));
        assertThat(requested.cost()).isEqualTo(route.openingCost());
        assertThat(requested.grossCost()).isEqualTo(route.grossCost());
        assertThat(requested.discountPercent()).isEqualTo(70);
        assertThat(requested.hubId()).isEqualTo(hub);
        assertThat(requested.requestId()).isEqualTo(debit);
        RoutePaymentRequested payment = (RoutePaymentRequested) events.get(1);
        assertThat(payment.requestId()).isEqualTo(debit);
        assertThat(payment.amount()).isEqualTo(route.openingCost());
        assertThat(payment.playerId()).isEqualTo(player);
        assertThat(payment.eventId()).isNotEqualTo(requested.eventId());
    }

    @Test
    void originAndDestinationMustDiffer() {
        AirportRef otherDxb = new AirportRef(new Iata("DXB"), new Coordinates(25, 55));

        assertThatThrownBy(() -> Route.request(RouteId.newId(), player, HubId.newId(), DXB, otherDxb, ROUTE_PRICING,
                0, debit, T0, null))
                .isInstanceOf(SameAirportException.class)
                .hasFieldOrPropertyWithValue("code", "network.same_airport");
    }

    @Test
    void theDiscountShrinksWithTheRoutesOpenedAtTheHub() {
        Route third = Route.request(RouteId.newId(), player, HubId.newId(), DXB, LHR, ROUTE_PRICING, 2, debit, T0, null);

        assertThat(third.discountPercent()).isEqualTo(51);
        assertThat(third.openingCost().amount()).isEqualTo(599_700 - 599_700 * 51 / 100);
    }

    @Test
    void aRouteNeedsAHubAndTheMinimumDistance() {
        assertThatThrownBy(() -> Route.request(RouteId.newId(), player, null, DXB, LHR, ROUTE_PRICING, 0, debit, T0, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Route.request(RouteId.newId(), player, HubId.newId(), DXB, SHJ, ROUTE_PRICING, 0,
                debit, T0, null))
                .isInstanceOf(TooCloseException.class)
                .hasFieldOrPropertyWithValue("code", "network.too_close");
    }

    @Test
    void openedCarriesTheHub() {
        HubId hub = HubId.newId();
        Route route = Route.request(RouteId.newId(), player, hub, DXB, LHR, ROUTE_PRICING, 0, debit, T0, null);
        route.pullDomainEvents();

        route.confirmPayment(debit, later);

        assertThat(((RouteOpened) route.pullDomainEvents().get(0)).hubId()).isEqualTo(hub);
    }

    // --- confirmPayment ------------------------------------------------------------------------

    @Test
    void confirmedPaymentActivatesTheRoute() {
        Route route = pendingRoute(player, debit);

        assertThat(route.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.OPENED);

        assertThat(route.status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(route.openedAt()).contains(later);
        RouteOpened opened = (RouteOpened) route.pullDomainEvents().get(0);
        assertThat(opened.routeId()).isEqualTo(route.id());
        assertThat(opened.origin()).isEqualTo(DXB);
        assertThat(opened.destination()).isEqualTo(LHR);
        assertThat(opened.distanceKm()).isEqualTo(route.distanceKm());
    }

    @Test
    void repeatedConfirmationIsANoOp() {
        Route route = pendingRoute(player, debit);
        route.confirmPayment(debit, later);
        route.pullDomainEvents();

        assertThat(route.confirmPayment(debit, later.plusSeconds(1))).isEqualTo(PaymentOutcome.NO_CHANGE);

        assertThat(route.openedAt()).contains(later);
        assertThat(route.pullDomainEvents()).isEmpty();
    }

    @Test
    void paymentAnswersNeedTheRoutesOwnRequestId() {
        Route route = pendingRoute(player, debit);
        RequestId other = RequestId.newId();

        assertThatThrownBy(() -> route.confirmPayment(other, later))
                .isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "network.request_mismatch");
        assertThatThrownBy(() -> route.rejectPayment(other, NO_FUNDS, later))
                .hasFieldOrPropertyWithValue("code", "network.request_mismatch");
        assertThat(route.status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
    }

    @Test
    void latePaymentForACancelledRouteRequestsOneRefund() {
        Route route = pendingRoute(player, debit);
        route.cancelIfPaymentOverdue(T0.plus(TIMEOUT), TIMEOUT);
        route.pullDomainEvents();

        assertThat(route.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.REFUND_REQUESTED);

        assertThat(route.status()).isEqualTo(RouteStatus.CANCELLED);
        assertThat(route.refundRequestId()).isPresent();
        RouteRefundRequested refund = (RouteRefundRequested) route.pullDomainEvents().get(0);
        assertThat(refund.refundRequestId()).isEqualTo(route.refundRequestId().get()).isNotEqualTo(debit);
        assertThat(refund.amount()).isEqualTo(route.openingCost());
        assertThat(refund.playerId()).isEqualTo(player);

        // The same late answer again (redelivery, or the wallet re-publishing it): no second refund.
        assertThat(route.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(route.pullDomainEvents()).isEmpty();
    }

    @Test
    void paymentForAClosedRouteChangesNothing() {
        Route route = pendingRoute(player, debit);
        route.confirmPayment(debit, later);
        route.close(later);
        route.pullDomainEvents();

        assertThat(route.confirmPayment(debit, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(route.status()).isEqualTo(RouteStatus.CLOSED);
    }

    // --- rejectPayment -------------------------------------------------------------------------

    @Test
    void rejectedPaymentCancelsTheRouteWithTheWalletsCode() {
        Route route = pendingRoute(player, debit);

        assertThat(route.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.CANCELLED);

        assertThat(route.status()).isEqualTo(RouteStatus.CANCELLED);
        assertThat(route.cancelReason()).contains(NO_FUNDS);
        assertThat(route.cancelledAt()).contains(later);
        RouteOpeningCancelled cancelled = (RouteOpeningCancelled) route.pullDomainEvents().get(0);
        assertThat(cancelled.reason().code()).isEqualTo("wallet.insufficient_funds");
        assertThat(cancelled.routeId()).isEqualTo(route.id());
    }

    @Test
    void repeatedRejectionIsANoOp() {
        Route route = pendingRoute(player, debit);
        route.rejectPayment(debit, NO_FUNDS, later);
        route.pullDomainEvents();

        assertThat(route.rejectPayment(debit, NO_FUNDS, later.plusSeconds(1))).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(route.cancelledAt()).contains(later);
        assertThat(route.pullDomainEvents()).isEmpty();
    }

    @Test
    void rejectionOfAnActiveRouteChangesNothing() {
        Route route = pendingRoute(player, debit);
        route.confirmPayment(debit, later);
        route.pullDomainEvents();

        assertThat(route.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(route.status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(route.pullDomainEvents()).isEmpty();
    }

    // --- timeout -----------------------------------------------------------------------------------

    @Test
    void paymentIsOverdueOnlyAfterTheTimeoutAndOnlyWhilePending() {
        Route route = pendingRoute(player, debit);

        assertThat(route.isPaymentOverdue(T0.plus(TIMEOUT).minusMillis(1), TIMEOUT)).isFalse();
        assertThat(route.isPaymentOverdue(T0.plus(TIMEOUT), TIMEOUT)).isTrue();

        route.confirmPayment(debit, later);
        assertThat(route.isPaymentOverdue(T0.plus(TIMEOUT.multipliedBy(2)), TIMEOUT)).isFalse();
    }

    @Test
    void overduePaymentCancelsWithTheTimeoutReason() {
        Route route = pendingRoute(player, debit);
        Instant now = T0.plus(TIMEOUT).plusSeconds(1);

        assertThat(route.cancelIfPaymentOverdue(T0.plusSeconds(1), TIMEOUT)).isFalse();
        assertThat(route.pullDomainEvents()).isEmpty();

        assertThat(route.cancelIfPaymentOverdue(now, TIMEOUT)).isTrue();
        assertThat(route.status()).isEqualTo(RouteStatus.CANCELLED);
        assertThat(route.cancelReason()).contains(CancelReason.TIMEOUT);
        RouteOpeningCancelled cancelled = (RouteOpeningCancelled) route.pullDomainEvents().get(0);
        assertThat(cancelled.reason().code()).isEqualTo("network.payment_timeout");

        assertThat(route.cancelIfPaymentOverdue(now, TIMEOUT)).isFalse();
        assertThat(route.pullDomainEvents()).isEmpty();
    }

    @Test
    void aRejectionAfterTheTimeoutChangesNothing() {
        Route route = pendingRoute(player, debit);
        route.cancelIfPaymentOverdue(T0.plus(TIMEOUT), TIMEOUT);
        route.pullDomainEvents();

        assertThat(route.rejectPayment(debit, NO_FUNDS, later)).isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(route.cancelReason()).contains(CancelReason.TIMEOUT);
    }

    // --- close -------------------------------------------------------------------------------------

    @Test
    void anActiveRouteCanBeClosed() {
        Route route = pendingRoute(player, debit);
        route.confirmPayment(debit, later);
        route.pullDomainEvents();

        route.close(later.plusSeconds(60));

        assertThat(route.status()).isEqualTo(RouteStatus.CLOSED);
        assertThat(route.closedAt()).contains(later.plusSeconds(60));
        RouteClosed closed = (RouteClosed) route.pullDomainEvents().get(0);
        assertThat(closed.routeId()).isEqualTo(route.id());
        assertThat(closed.playerId()).isEqualTo(player);
    }

    @Test
    void onlyAnActiveRouteCanBeClosed() {
        Route pending = pendingRoute(player, debit);
        assertThatThrownBy(() -> pending.close(later))
                .isInstanceOf(RouteNotActiveException.class)
                .hasFieldOrPropertyWithValue("code", "network.route_not_active");

        Route cancelled = pendingRoute(player, debit);
        cancelled.rejectPayment(debit, NO_FUNDS, later);
        assertThatThrownBy(() -> cancelled.close(later)).isInstanceOf(RouteNotActiveException.class);

        Route closed = pendingRoute(player, debit);
        closed.confirmPayment(debit, later);
        closed.close(later);
        assertThatThrownBy(() -> closed.close(later)).isInstanceOf(RouteNotActiveException.class);
    }

    @Test
    void openedCarriesTheMarketSizesStoredAtTheRequest() {
        RouteMarketSizes sizes = new RouteMarketSizes(new MarketSize(10), new MarketSize(7));
        Route route = Route.request(RouteId.newId(), player, HubId.newId(), DXB, LHR, ROUTE_PRICING, 0, debit, T0,
                sizes);
        route.pullDomainEvents();
        assertThat(route.marketSizes()).isEqualTo(sizes);

        route.confirmPayment(debit, later);

        RouteOpened opened = (RouteOpened) route.pullDomainEvents().get(0);
        assertThat(opened.marketSizes().fromSize()).contains(new MarketSize(10));
        assertThat(opened.marketSizes().toSize()).contains(new MarketSize(7));
    }

    @Test
    void aRouteWithoutSizesOpensWithUnknownSizes() {
        // Requested before round 7 (restored) or against a World that sent no size.
        Route old = Route.restore(RouteId.newId(), player, null, DXB, LHR, 5_479, Money.cash(597_900),
                Money.cash(597_900), 0, debit, RouteStatus.PENDING_PAYMENT, null, null, T0, null, null, null, null);
        assertThat(old.marketSizes()).isEqualTo(RouteMarketSizes.UNKNOWN);

        old.confirmPayment(debit, later);

        RouteOpened opened = (RouteOpened) old.pullDomainEvents().get(0);
        assertThat(opened.marketSizes().fromSize()).isEmpty();
        assertThat(opened.marketSizes().toSize()).isEmpty();
        Route half = Route.request(RouteId.newId(), player, HubId.newId(), DXB, LHR, ROUTE_PRICING, 0, debit, T0,
                new RouteMarketSizes(null, new MarketSize(3)));
        assertThat(half.marketSizes().fromSize()).isEmpty();
        assertThat(half.marketSizes().toSize()).contains(new MarketSize(3));
    }

    @Test
    void marketSizesAreOneToTen() {
        assertThat(MarketSize.ofNullable(null)).isNull();
        assertThat(MarketSize.ofNullable(1)).isEqualTo(new MarketSize(1));
        assertThat(new MarketSize(10).value()).isEqualTo(10);
        assertThatThrownBy(() -> new MarketSize(0)).isInstanceOf(InvariantViolationException.class)
                .hasFieldOrPropertyWithValue("code", "network.invalid_market_size");
        assertThatThrownBy(() -> new MarketSize(11)).isInstanceOf(InvariantViolationException.class);
        assertThat(RouteMarketSizes.of(withSize(DXB_PROFILE, 10), LHR_PROFILE))
                .isEqualTo(new RouteMarketSizes(new MarketSize(10), null));
        assertThat(RouteMarketSizes.of(null, null)).isEqualTo(RouteMarketSizes.UNKNOWN);
    }

    // --- restore -------------------------------------------------------------------------------

    @Test
    void restoreRecordsNoEventsAndChecksConsistency() {
        // A route from before hubs: no hub, gross = cost, no discount.
        Route route = Route.restore(RouteId.newId(), player, null, DXB, LHR, 5_479, Money.cash(597_900),
                Money.cash(597_900), 0, debit, RouteStatus.ACTIVE, null, null, T0, later, null, null, null);
        assertThat(route.pullDomainEvents()).isEmpty();
        assertThat(route.status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(route.hubId()).isEmpty();

        assertThatThrownBy(() -> Route.restore(RouteId.newId(), player, null, DXB, LHR, 5_479, Money.cash(1),
                Money.cash(1), 0, debit, RouteStatus.CANCELLED, null, null, T0, null, later, null, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Route.restore(RouteId.newId(), player, null, DXB, LHR, 5_479, Money.cash(1),
                Money.cash(1), 0, debit, RouteStatus.ACTIVE, null, RequestId.newId(), T0, later, null, null, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> Route.restore(RouteId.newId(), player, null, DXB, LHR, 5_479, Money.cash(2),
                Money.cash(1), 0, debit, RouteStatus.ACTIVE, null, null, T0, later, null, null, null))
                .isInstanceOf(InvariantViolationException.class); // cost above gross
    }

    @Test
    void ownership() {
        Route route = pendingRoute(player, debit);
        assertThat(route.isOwnedBy(player)).isTrue();
        assertThat(route.isOwnedBy(player())).isFalse();
    }
}
