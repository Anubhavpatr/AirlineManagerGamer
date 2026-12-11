package com.airlinemanager.network.application;

import com.airlinemanager.network.application.InMemoryFakes.FakeAirportCatalogue;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryRouteRepository;
import com.airlinemanager.network.application.InMemoryFakes.MutableClock;
import com.airlinemanager.network.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.application.service.CloseRouteService;
import com.airlinemanager.network.application.service.GetRoutesService;
import com.airlinemanager.network.application.service.HandleWalletAnswerService;
import com.airlinemanager.network.application.service.OpenRouteService;
import com.airlinemanager.network.application.service.PaymentTimeoutService;
import com.airlinemanager.network.application.service.RouteRequester;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AirportsUnavailableException;
import com.airlinemanager.network.domain.exception.RouteAlreadyExistsException;
import com.airlinemanager.network.domain.exception.RouteNotActiveException;
import com.airlinemanager.network.domain.exception.RouteNotFoundException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.Route;
import com.airlinemanager.network.domain.model.RouteId;
import com.airlinemanager.network.domain.model.RouteStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static com.airlinemanager.network.domain.Fixtures.DXB;
import static com.airlinemanager.network.domain.Fixtures.JFK;
import static com.airlinemanager.network.domain.Fixtures.LHR;
import static com.airlinemanager.network.domain.Fixtures.PRICING;
import static com.airlinemanager.network.domain.Fixtures.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteUseCasesTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CancelReason NO_FUNDS = new CancelReason(CancelReason.INSUFFICIENT_FUNDS);

    final InMemoryRouteRepository routes = new InMemoryRouteRepository();
    final FakeAirportCatalogue airports = new FakeAirportCatalogue().with(DXB, LHR, JFK);
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final OpenRouteService openRoute = new OpenRouteService(airports,
            new RouteRequester(routes, events, PRICING, clock));
    final HandleWalletAnswerService handleAnswer = new HandleWalletAnswerService(routes, inbox, events, clock);
    final CloseRouteService closeRoute = new CloseRouteService(routes, events, clock);
    final GetRoutesService getRoutes = new GetRoutesService(routes);
    final PaymentTimeoutService timeout = new PaymentTimeoutService(routes, events, clock, TIMEOUT);

    final PlayerId player = new PlayerId(UUID.randomUUID());

    RouteView open(String from, String to) {
        return openRoute.open(new OpenRouteCommand(player, new Iata(from), new Iata(to)));
    }

    RequestId debitRequestOf(RouteView view) {
        return routes.get(view.routeId()).debitRequestId();
    }

    Outcome debited(RouteView view) {
        return handleAnswer.handle(WalletAnswerCommand.debited(UUID.randomUUID(), debitRequestOf(view), player));
    }

    Outcome rejected(RouteView view) {
        return handleAnswer.handle(WalletAnswerCommand.rejected(UUID.randomUUID(), debitRequestOf(view), player,
                NO_FUNDS));
    }

    // --- open --------------------------------------------------------------------------------------

    @Test
    void openingARouteEmitsTheRequestAndTheDebitCommandInOneGo() {
        RouteView view = open("DXB", "LHR");

        assertThat(view.status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
        assertThat(view.cost()).isEqualTo(50_000 + 100 * view.distanceKm());
        assertThat(view.from()).isEqualTo(new Iata("DXB"));
        assertThat(routes.size()).isEqualTo(1);
        assertThat(routes.locks).containsExactly("pair:" + player + ":DXB-LHR");

        RouteOpeningRequested requested = events.ofType(RouteOpeningRequested.class).get(0);
        RoutePaymentRequested payment = events.ofType(RoutePaymentRequested.class).get(0);
        assertThat(events.published).hasSize(2);
        assertThat(requested.requestId()).isEqualTo(payment.requestId()).isEqualTo(debitRequestOf(view));
        assertThat(payment.amount().amount()).isEqualTo(view.cost());
        assertThat(payment.playerId()).isEqualTo(player);
    }

    @Test
    void sameAirportFailsBeforeAnyLookup() {
        assertThatThrownBy(() -> open("DXB", "DXB")).isInstanceOf(SameAirportException.class);
        assertThat(airports.lookups).isEmpty();
        assertThat(events.published).isEmpty();
    }

    @Test
    void unknownAirportIsNotFound() {
        assertThatThrownBy(() -> open("DXB", "XXX"))
                .isInstanceOf(AirportNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "network.airport_not_found");
        assertThat(routes.size()).isZero();
        assertThat(events.published).isEmpty();
    }

    @Test
    void worldDownIsUnavailable() {
        airports.unavailable = true;
        assertThatThrownBy(() -> open("DXB", "LHR")).isInstanceOf(AirportsUnavailableException.class);
        assertThat(routes.size()).isZero();
    }

    @Test
    void aSecondRouteForTheSamePairInEitherDirectionIsRefused() {
        open("DXB", "LHR");
        events.published.clear();

        assertThatThrownBy(() -> open("DXB", "LHR"))
                .isInstanceOf(RouteAlreadyExistsException.class)
                .hasFieldOrPropertyWithValue("code", "network.route_exists");
        assertThatThrownBy(() -> open("LHR", "DXB")).isInstanceOf(RouteAlreadyExistsException.class);
        assertThat(events.published).isEmpty();

        // Another pair, or another player, is fine.
        open("LHR", "JFK");
        openRoute.open(new OpenRouteCommand(new PlayerId(UUID.randomUUID()), new Iata("LHR"), new Iata("DXB")));
        assertThat(routes.size()).isEqualTo(3);
    }

    @Test
    void aCancelledOrClosedRouteDoesNotBlockItsPair() {
        RouteView first = open("DXB", "LHR");
        rejected(first);
        RouteView second = open("LHR", "DXB");
        debited(second);
        closeRoute.close(player, second.routeId());

        RouteView third = open("DXB", "LHR");

        assertThat(third.status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
        assertThat(routes.size()).isEqualTo(3);
    }

    // --- wallet answers --------------------------------------------------------------------------

    @Test
    void debitedActivatesTheRoute() {
        RouteView view = open("DXB", "LHR");
        events.published.clear();

        assertThat(debited(view)).isEqualTo(Outcome.OPENED);

        Route route = routes.get(view.routeId());
        assertThat(route.status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(route.openedAt()).contains(T0);
        assertThat(events.ofType(RouteOpened.class)).singleElement()
                .satisfies(e -> assertThat(e.routeId()).isEqualTo(view.routeId()));
        assertThat(routes.locks).contains("request:" + route.debitRequestId());
    }

    @Test
    void rejectedCancelsTheRoute() {
        RouteView view = open("DXB", "LHR");
        events.published.clear();

        assertThat(rejected(view)).isEqualTo(Outcome.CANCELLED);

        assertThat(routes.get(view.routeId()).status()).isEqualTo(RouteStatus.CANCELLED);
        assertThat(getRoutes.getRoute(player, view.routeId()).cancelReason()).isEqualTo("wallet.insufficient_funds");
        assertThat(events.ofType(RouteOpeningCancelled.class)).singleElement()
                .satisfies(e -> assertThat(e.reason()).isEqualTo(NO_FUNDS));
    }

    @Test
    void aRedeliveredAnswerIsDroppedByTheInbox() {
        RouteView view = open("DXB", "LHR");
        WalletAnswerCommand answer = WalletAnswerCommand.debited(UUID.randomUUID(), debitRequestOf(view), player);
        handleAnswer.handle(answer);
        events.published.clear();

        assertThat(handleAnswer.handle(answer)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(events.published).isEmpty();
    }

    @Test
    void aRepeatedAnswerWithANewEventIdChangesNothing() {
        RouteView view = open("DXB", "LHR");
        debited(view);
        RouteView other = open("LHR", "JFK");
        rejected(other);
        events.published.clear();

        assertThat(debited(view)).isEqualTo(Outcome.NO_CHANGE);
        assertThat(rejected(other)).isEqualTo(Outcome.NO_CHANGE);
        assertThat(events.published).isEmpty();
    }

    @Test
    void answersToUnknownRequestsOrOtherPlayersAreIgnored() {
        RouteView view = open("DXB", "LHR");
        events.published.clear();

        assertThat(handleAnswer.handle(WalletAnswerCommand.debited(UUID.randomUUID(), RequestId.newId(), player)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
        assertThat(handleAnswer.handle(WalletAnswerCommand.debited(UUID.randomUUID(), debitRequestOf(view),
                new PlayerId(UUID.randomUUID())))).isEqualTo(Outcome.UNKNOWN_REQUEST);

        assertThat(routes.get(view.routeId()).status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
        assertThat(events.published).isEmpty();
    }

    // --- timeout -----------------------------------------------------------------------------------

    @Test
    void timeoutJobCancelsOnlyOverduePendingRoutes() {
        RouteView overdue = open("DXB", "LHR");
        RouteView paid = open("LHR", "JFK");
        debited(paid);
        clock.advance(Duration.ofMinutes(5));
        RouteView recent = open("DXB", "JFK");
        clock.advance(Duration.ofMinutes(5));
        events.published.clear();

        assertThat(timeout.overduePayments()).containsExactly(overdue.routeId());
        assertThat(timeout.cancelIfOverdue(overdue.routeId())).isTrue();

        assertThat(routes.get(overdue.routeId()).cancelReason()).contains(CancelReason.TIMEOUT);
        assertThat(routes.get(paid.routeId()).status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(routes.get(recent.routeId()).status()).isEqualTo(RouteStatus.PENDING_PAYMENT);
        assertThat(events.ofType(RouteOpeningCancelled.class)).singleElement()
                .satisfies(e -> assertThat(e.reason().code()).isEqualTo("network.payment_timeout"));
        assertThat(timeout.overduePayments()).isEmpty();
    }

    @Test
    void timeoutRechecksUnderTheLock() {
        RouteView view = open("DXB", "LHR");
        clock.advance(TIMEOUT);
        assertThat(timeout.overduePayments()).containsExactly(view.routeId());
        debited(view); // the answer arrives between listing and cancelling
        events.published.clear();

        assertThat(timeout.cancelIfOverdue(view.routeId())).isFalse();
        assertThat(timeout.cancelIfOverdue(RouteId.newId())).isFalse();
        assertThat(routes.get(view.routeId()).status()).isEqualTo(RouteStatus.ACTIVE);
        assertThat(events.published).isEmpty();
    }

    @Test
    void aLatePaymentAfterTheTimeoutIsRefundedOnce() {
        RouteView view = open("DXB", "LHR");
        clock.advance(TIMEOUT);
        timeout.cancelIfOverdue(view.routeId());
        events.published.clear();

        assertThat(debited(view)).isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(debited(view)).isEqualTo(Outcome.NO_CHANGE);

        Route route = routes.get(view.routeId());
        assertThat(route.status()).isEqualTo(RouteStatus.CANCELLED);
        assertThat(events.ofType(RouteRefundRequested.class)).singleElement().satisfies(refund -> {
            assertThat(refund.refundRequestId()).isEqualTo(route.refundRequestId().orElseThrow());
            assertThat(refund.refundRequestId()).isNotEqualTo(route.debitRequestId());
            assertThat(refund.amount().amount()).isEqualTo(view.cost());
        });
    }

    @Test
    void aTimeoutMustBePositive() {
        assertThatThrownBy(() -> new PaymentTimeoutService(routes, events, clock, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // --- close and queries ---------------------------------------------------------------------

    @Test
    void closingAnActiveRoute() {
        RouteView view = open("DXB", "LHR");
        debited(view);
        events.published.clear();

        closeRoute.close(player, view.routeId());

        assertThat(routes.get(view.routeId()).status()).isEqualTo(RouteStatus.CLOSED);
        assertThat(events.ofType(RouteClosed.class)).hasSize(1);
        assertThat(routes.locks).contains("update:" + view.routeId());
    }

    @Test
    void closingAPendingRouteIsRefused() {
        RouteView view = open("DXB", "LHR");
        assertThatThrownBy(() -> closeRoute.close(player, view.routeId())).isInstanceOf(RouteNotActiveException.class);
    }

    @Test
    void anotherPlayersRouteIsNotFound() {
        RouteView view = open("DXB", "LHR");
        debited(view);
        PlayerId stranger = new PlayerId(UUID.randomUUID());

        assertThatThrownBy(() -> closeRoute.close(stranger, view.routeId()))
                .isInstanceOf(RouteNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "network.route_not_found");
        assertThatThrownBy(() -> getRoutes.getRoute(stranger, view.routeId())).isInstanceOf(RouteNotFoundException.class);
        assertThat(getRoutes.listRoutes(stranger)).isEmpty();
        assertThat(routes.get(view.routeId()).status()).isEqualTo(RouteStatus.ACTIVE);
    }

    @Test
    void listIsNewestFirstWithEveryStatus() {
        RouteView first = open("DXB", "LHR");
        rejected(first);
        clock.advance(Duration.ofSeconds(1));
        RouteView second = open("LHR", "JFK");

        assertThat(getRoutes.listRoutes(player)).extracting(RouteView::routeId)
                .containsExactly(second.routeId(), first.routeId());
        assertThat(getRoutes.listRoutes(player)).extracting(RouteView::status)
                .containsExactly(RouteStatus.PENDING_PAYMENT, RouteStatus.CANCELLED);
    }
}
