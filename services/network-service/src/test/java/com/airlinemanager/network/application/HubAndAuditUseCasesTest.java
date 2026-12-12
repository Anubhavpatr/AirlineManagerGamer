package com.airlinemanager.network.application;

import com.airlinemanager.network.application.InMemoryFakes.FakeAirportCatalogue;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryHubRepository;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryProcessedEvents;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryRouteAuditRepository;
import com.airlinemanager.network.application.InMemoryFakes.InMemoryRouteRepository;
import com.airlinemanager.network.application.InMemoryFakes.MutableClock;
import com.airlinemanager.network.application.InMemoryFakes.RecordingEventPublisher;
import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.in.BuyHubCommand;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.network.application.port.in.HubQuoteView;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.application.port.in.OpenRouteCommand;
import com.airlinemanager.network.application.port.in.OverdueBatch;
import com.airlinemanager.network.application.port.in.OverduePayment;
import com.airlinemanager.network.application.port.in.RequestAuditCommand;
import com.airlinemanager.network.application.port.in.RouteQuoteView;
import com.airlinemanager.network.application.port.in.RouteView;
import com.airlinemanager.network.application.port.in.WalletAnswerCommand;
import com.airlinemanager.network.application.service.AuditRequester;
import com.airlinemanager.network.application.service.BuyHubService;
import com.airlinemanager.network.application.service.CloseRouteService;
import com.airlinemanager.network.application.service.GetAuditsService;
import com.airlinemanager.network.application.service.GetHubsService;
import com.airlinemanager.network.application.service.HandleWalletAnswerService;
import com.airlinemanager.network.application.service.HubPurchaser;
import com.airlinemanager.network.application.service.OpenRouteService;
import com.airlinemanager.network.application.service.PaymentTimeoutService;
import com.airlinemanager.network.application.service.QuoteRouteService;
import com.airlinemanager.network.application.service.RequestAuditService;
import com.airlinemanager.network.application.service.RouteRequester;
import com.airlinemanager.network.domain.event.AuditPaymentRequested;
import com.airlinemanager.network.domain.event.AuditRefundRequested;
import com.airlinemanager.network.domain.event.HubOpened;
import com.airlinemanager.network.domain.event.HubPaymentRequested;
import com.airlinemanager.network.domain.event.HubPurchaseCancelled;
import com.airlinemanager.network.domain.event.HubRefundRequested;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.exception.AirportNotFoundException;
import com.airlinemanager.network.domain.exception.AuditNotFoundException;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.exception.HubNotFoundException;
import com.airlinemanager.network.domain.exception.HubRequiredException;
import com.airlinemanager.network.domain.exception.SameAirportException;
import com.airlinemanager.network.domain.exception.TooCloseException;
import com.airlinemanager.network.domain.model.AirportRef;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditResult;
import com.airlinemanager.network.domain.model.AuditStatus;
import com.airlinemanager.network.domain.model.CancelReason;
import com.airlinemanager.network.domain.model.Coordinates;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubStatus;
import com.airlinemanager.network.domain.model.Iata;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static com.airlinemanager.network.domain.Fixtures.AUDIT_PRICING;
import static com.airlinemanager.network.domain.Fixtures.DEMAND;
import static com.airlinemanager.network.domain.Fixtures.DXB_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.HUB_PRICING;
import static com.airlinemanager.network.domain.Fixtures.JFK_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.LHR_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.ROUTE_PRICING;
import static com.airlinemanager.network.domain.Fixtures.SHJ_PROFILE;
import static com.airlinemanager.network.domain.Fixtures.T0;
import static com.airlinemanager.network.domain.Fixtures.profile;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hubs, audits, the route discount and quotes (ADR 0015) against in-memory fakes. */
class HubAndAuditUseCasesTest {

    static final Duration TIMEOUT = Duration.ofMinutes(10);
    static final CancelReason NO_FUNDS = new CancelReason(CancelReason.INSUFFICIENT_FUNDS);

    final InMemoryRouteRepository routes = new InMemoryRouteRepository();
    final InMemoryHubRepository hubs = new InMemoryHubRepository();
    final InMemoryRouteAuditRepository audits = new InMemoryRouteAuditRepository();
    /** CDG, ORD and FRA are extra destinations so one hub can open many routes. */
    final FakeAirportCatalogue airports = new FakeAirportCatalogue().with(DXB_PROFILE, LHR_PROFILE, JFK_PROFILE,
            SHJ_PROFILE,
            profile(new AirportRef(new Iata("CDG"),
                    new Coordinates(49.0097, 2.5479)),
                    "Charles de Gaulle", "Paris", "FR", "France", "EU", 10, 67_000_000, 5, 3_850),
            profile(new AirportRef(new Iata("ORD"),
                    new Coordinates(41.9742, -87.9073)),
                    "O'Hare", "Chicago", "US", "United States", "NA", 10, 74_000_000, 5, 4_200),
            profile(new AirportRef(new Iata("FRA"),
                    new Coordinates(50.0379, 8.5622)),
                    "Frankfurt", "Frankfurt", "DE", "Germany", "EU", 10, 60_000_000, 5, 3_500));
    final InMemoryProcessedEvents inbox = new InMemoryProcessedEvents();
    final RecordingEventPublisher events = new RecordingEventPublisher();
    final MutableClock clock = new MutableClock(T0);

    final BuyHubService buyHub = new BuyHubService(airports, new HubPurchaser(hubs, events, HUB_PRICING, clock));
    final GetHubsService getHubs = new GetHubsService(hubs, routes, airports, HUB_PRICING);
    final OpenRouteService openRoute = new OpenRouteService(hubs, airports,
            new RouteRequester(routes, hubs, events, ROUTE_PRICING, clock));
    final QuoteRouteService quoteRoute = new QuoteRouteService(hubs, routes, airports, ROUTE_PRICING);
    final CloseRouteService closeRoute = new CloseRouteService(routes, events, clock);
    final RequestAuditService requestAudit = new RequestAuditService(hubs, airports,
            new AuditRequester(audits, events, ROUTE_PRICING, AUDIT_PRICING, clock));
    final GetAuditsService getAudits = new GetAuditsService(audits);
    final HandleWalletAnswerService handleAnswer = new HandleWalletAnswerService(routes, hubs, audits, inbox, events,
            ROUTE_PRICING, DEMAND, clock);
    final PaymentTimeoutService timeout = new PaymentTimeoutService(routes, hubs, audits, events, clock, TIMEOUT);

    final PlayerId player = new PlayerId(UUID.randomUUID());

    HubView buy(String iata) {
        return buyHub.buy(new BuyHubCommand(player, new Iata(iata)));
    }

    RouteView open(String from, String to) {
        return openRoute.open(new OpenRouteCommand(player, new Iata(from), new Iata(to)));
    }

    AuditView audit(String from, String to) {
        return requestAudit.request(new RequestAuditCommand(player, new Iata(from), new Iata(to)));
    }

    Outcome debited(RequestId requestId) {
        return handleAnswer.handle(WalletAnswerCommand.debited(UUID.randomUUID(), requestId, player));
    }

    Outcome rejected(RequestId requestId) {
        return handleAnswer.handle(WalletAnswerCommand.rejected(UUID.randomUUID(), requestId, player, NO_FUNDS));
    }

    RequestId debitOf(HubView hub) {
        return hubs.get(hub.hubId()).debitRequestId().orElseThrow();
    }

    RequestId debitOf(RouteView route) {
        return routes.get(route.routeId()).debitRequestId();
    }

    RequestId debitOf(AuditView audit) {
        return audits.get(audit.auditId()).debitRequestId();
    }

    // --- hubs ------------------------------------------------------------------------------------

    @Test
    void theFirstHubIsFreeAndActiveAtOnce() {
        HubView hub = buy("DXB");

        assertThat(hub.status()).isEqualTo(HubStatus.ACTIVE);
        assertThat(hub.free()).isTrue();
        assertThat(hub.price()).isZero();
        assertThat(hub.activeAt()).isEqualTo(T0);
        assertThat(hubs.locks).containsExactly("player:" + player);
        assertThat(events.published).singleElement().isInstanceOf(HubOpened.class); // no wallet request
        assertThat(getHubs.listHubs(player)).extracting(HubView::iata).containsExactly(new Iata("DXB"));
    }

    @Test
    void aSecondHubIsPaidThroughTheWallet() {
        buy("DXB");
        events.published.clear();

        HubView second = buy("LHR");

        // (100,000 + 0.01 × 80,000,000) × 1.5
        assertThat(second.price()).isEqualTo(1_350_000);
        assertThat(second.free()).isFalse();
        assertThat(second.status()).isEqualTo(HubStatus.PENDING_PAYMENT);
        assertThat(events.ofType(HubPaymentRequested.class)).singleElement().satisfies(p -> {
            assertThat(p.amount().amount()).isEqualTo(1_350_000);
            assertThat(p.requestId()).isEqualTo(debitOf(second));
        });
        events.published.clear();

        assertThat(debited(debitOf(second))).isEqualTo(Outcome.OPENED);

        assertThat(getHubs.getHub(player, second.hubId()).status()).isEqualTo(HubStatus.ACTIVE);
        assertThat(events.ofType(HubOpened.class)).singleElement()
                .satisfies(e -> assertThat(e.price().amount()).isEqualTo(1_350_000));
        assertThat(hubs.locks).contains("request:" + debitOf(second));
    }

    @Test
    void aPendingPurchaseCountsAsOwnedForTheNextPrice() {
        buy("DXB");
        buy("LHR"); // pending

        HubQuoteView quote = getHubs.quote(player, new Iata("JFK"));

        assertThat(quote.hubsOwned()).isEqualTo(2);
        assertThat(quote.free()).isFalse();
        assertThat(quote.price()).isEqualTo((100_000 + 620_000) * 2);
        assertThat(buy("JFK").price()).isEqualTo(quote.price());
    }

    @Test
    void hubQuoteForANewPlayerIsFree() {
        HubQuoteView quote = getHubs.quote(player, new Iata("DXB"));

        assertThat(quote).isEqualTo(new HubQuoteView(new Iata("DXB"), 0, true, 0));
        assertThatThrownBy(() -> getHubs.quote(player, new Iata("XXX"))).isInstanceOf(AirportNotFoundException.class);
    }

    @Test
    void aRejectedPurchaseIsCancelledAndTheAirportCanBeBoughtAgain() {
        buy("DXB");
        HubView lhr = buy("LHR");
        events.published.clear();

        assertThat(rejected(debitOf(lhr))).isEqualTo(Outcome.CANCELLED);

        HubView cancelled = getHubs.getHub(player, lhr.hubId());
        assertThat(cancelled.status()).isEqualTo(HubStatus.CANCELLED);
        assertThat(cancelled.cancelReason()).isEqualTo("wallet.insufficient_funds");
        assertThat(events.ofType(HubPurchaseCancelled.class)).singleElement()
                .satisfies(e -> assertThat(e.reason()).isEqualTo(NO_FUNDS));
        assertThat(buy("LHR").status()).isEqualTo(HubStatus.PENDING_PAYMENT);
    }

    @Test
    void oneHubPerAirport() {
        buy("DXB");
        assertThatThrownBy(() -> buy("DXB"))
                .isInstanceOf(HubAlreadyExistsException.class)
                .hasFieldOrPropertyWithValue("code", "network.hub_exists");
        HubView lhr = buy("LHR");
        assertThatThrownBy(() -> buy("LHR")).isInstanceOf(HubAlreadyExistsException.class); // pending blocks too
        assertThat(hubs.size()).isEqualTo(2);
        // Another player may own the same airport.
        assertThat(buyHub.buy(new BuyHubCommand(new PlayerId(UUID.randomUUID()), new Iata("DXB"))).free()).isTrue();
        assertThat(lhr.status()).isEqualTo(HubStatus.PENDING_PAYMENT);
    }

    @Test
    void anUnknownAirportIsNotFound() {
        assertThatThrownBy(() -> buy("XXX")).isInstanceOf(AirportNotFoundException.class);
        assertThat(hubs.size()).isZero();
    }

    @Test
    void anUnpaidHubTimesOutAndALatePaymentIsRefundedOnce() {
        buy("DXB");
        HubView lhr = buy("LHR");
        clock.advance(TIMEOUT);
        OverduePayment overdue = new OverduePayment(OverduePayment.Kind.HUB, lhr.hubId().value());
        assertThat(timeout.overduePayments()).containsExactly(overdue);
        events.published.clear();

        assertThat(timeout.cancelIfOverdue(overdue)).isTrue();
        assertThat(getHubs.getHub(player, lhr.hubId()).cancelReason()).isEqualTo("network.payment_timeout");
        assertThat(events.ofType(HubPurchaseCancelled.class)).hasSize(1);
        assertThat(timeout.cancelIfOverdue(overdue)).isFalse();

        assertThat(debited(debitOf(lhr))).isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(debited(debitOf(lhr))).isEqualTo(Outcome.NO_CHANGE);

        Hub hub = hubs.get(lhr.hubId());
        assertThat(hub.status()).isEqualTo(HubStatus.CANCELLED);
        assertThat(events.ofType(HubRefundRequested.class)).singleElement().satisfies(r -> {
            assertThat(r.refundRequestId()).isEqualTo(hub.refundRequestId().orElseThrow());
            assertThat(r.amount().amount()).isEqualTo(lhr.price());
        });
    }

    @Test
    void anotherPlayersHubIsNotFound() {
        HubView hub = buy("DXB");
        PlayerId stranger = new PlayerId(UUID.randomUUID());
        assertThatThrownBy(() -> getHubs.getHub(stranger, hub.hubId()))
                .isInstanceOf(HubNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "network.hub_not_found");
        assertThatThrownBy(() -> getHubs.getHub(player, HubId.newId())).isInstanceOf(HubNotFoundException.class);
        assertThat(getHubs.listHubs(stranger)).isEmpty();
    }

    // --- routes need a hub ---------------------------------------------------------------------------

    @Test
    void aRouteNeedsAnActiveHubAtItsOrigin() {
        assertThatThrownBy(() -> open("DXB", "LHR"))
                .isInstanceOf(HubRequiredException.class)
                .hasFieldOrPropertyWithValue("code", "network.hub_required");
        buy("DXB");
        HubView pendingLhr = buy("LHR");
        assertThatThrownBy(() -> open("LHR", "JFK")).isInstanceOf(HubRequiredException.class); // still pending
        assertThat(airports.lookups).doesNotContain(new Iata("JFK")); // refused before any lookup
        assertThat(routes.size()).isZero();

        debited(debitOf(pendingLhr));
        assertThat(open("LHR", "JFK").hubId()).isEqualTo(pendingLhr.hubId());
    }

    @Test
    void aRouteMustBeAtLeastOneHundredKilometres() {
        buy("DXB");
        assertThatThrownBy(() -> open("DXB", "SHJ"))
                .isInstanceOf(TooCloseException.class)
                .hasFieldOrPropertyWithValue("code", "network.too_close");
        assertThatThrownBy(() -> quoteRoute.quote(player, new Iata("DXB"), new Iata("SHJ")))
                .isInstanceOf(TooCloseException.class);
        assertThat(routes.size()).isZero();
        assertThat(events.ofType(RouteOpeningRequested.class)).isEmpty();
    }

    // --- the discount ---------------------------------------------------------------------------------

    @Test
    void theDiscountShrinksWithEveryRouteAndClosingDoesNotRestoreIt() {
        buy("DXB");

        RouteView first = open("DXB", "LHR");
        RouteView second = open("DXB", "JFK");
        RouteView third = open("DXB", "CDG");

        assertThat(first.discountPercent()).isEqualTo(70);
        assertThat(second.discountPercent()).isEqualTo(60);
        assertThat(third.discountPercent()).isEqualTo(51);
        assertThat(events.ofType(RouteOpeningRequested.class)).extracting(RouteOpeningRequested::discountPercent)
                .containsExactly(70, 60, 51);

        debited(debitOf(first));
        closeRoute.close(player, first.routeId());

        assertThat(open("DXB", "ORD").discountPercent()).isEqualTo(43); // the closed route still counts
    }

    @Test
    void aRouteCancelledForPaymentGivesItsStepBack() {
        buy("DXB");
        RouteView first = open("DXB", "LHR");
        rejected(debitOf(first));

        assertThat(open("DXB", "JFK").discountPercent()).isEqualTo(70);

        RouteView timedOut = open("DXB", "CDG"); // 60 %
        clock.advance(TIMEOUT);
        timeout.cancelIfOverdue(new OverduePayment(OverduePayment.Kind.ROUTE, timedOut.routeId().value()));
        assertThat(open("DXB", "ORD").discountPercent()).isEqualTo(60);
    }

    @Test
    void aNewHubStartsAtSeventyPercentAgain() {
        HubView dxb = buy("DXB");
        HubView lhr = buy("LHR");
        debited(debitOf(lhr));
        open("DXB", "JFK");
        open("DXB", "CDG");

        RouteView fromLhr = open("LHR", "JFK");

        assertThat(fromLhr.discountPercent()).isEqualTo(70);
        assertThat(fromLhr.hubId()).isEqualTo(lhr.hubId()).isNotEqualTo(dxb.hubId());
    }

    @Test
    void theQuoteIsWhatIsCharged() {
        buy("DXB");
        open("DXB", "LHR");

        RouteQuoteView quote = quoteRoute.quote(player, new Iata("DXB"), new Iata("JFK"));
        RouteView opened = open("DXB", "JFK");

        assertThat(quote.quote().routesOpenedAtHub()).isEqualTo(1);
        assertThat(quote.quote().discountPercent()).isEqualTo(60);
        assertThat(quote.quote().nextDiscountPercent()).isEqualTo(51);
        assertThat(quote.quote().distanceKm()).isEqualTo(opened.distanceKm());
        assertThat(quote.quote().grossPrice().amount()).isEqualTo(opened.grossCost());
        assertThat(quote.quote().price().amount()).isEqualTo(opened.cost());
        assertThat(events.ofType(RoutePaymentRequested.class).get(1).amount()).isEqualTo(quote.quote().price());
    }

    @Test
    void routeQuoteNeedsAHub() {
        assertThatThrownBy(() -> quoteRoute.quote(player, new Iata("DXB"), new Iata("LHR")))
                .isInstanceOf(HubRequiredException.class);
        buy("DXB");
        assertThatThrownBy(() -> quoteRoute.quote(player, new Iata("DXB"), new Iata("DXB")))
                .isInstanceOf(SameAirportException.class);
        assertThatThrownBy(() -> quoteRoute.quote(player, new Iata("DXB"), new Iata("XXX")))
                .isInstanceOf(AirportNotFoundException.class);
    }

    @Test
    void hubsShowTheirActiveRoutes() {
        HubView dxb = buy("DXB");
        RouteView lhr = open("DXB", "LHR");
        RouteView jfk = open("DXB", "JFK");
        open("DXB", "CDG"); // pending: not counted
        debited(debitOf(lhr));
        debited(debitOf(jfk));

        HubView shown = getHubs.getHub(player, dxb.hubId());

        assertThat(shown.routeCount()).isEqualTo(2);
        assertThat(shown.totalRouteKm()).isEqualTo(lhr.distanceKm() + jfk.distanceKm());
        assertThat(shown.runwayCategory()).isEqualTo(10);
        assertThat(shown.annualPassengers()).isEqualTo(87_000_000);
        assertThat(shown.taxPerFlight()).isEqualTo(4_850);
        assertThat(getHubs.listHubs(player)).singleElement().satisfies(h -> assertThat(h.routeCount()).isEqualTo(2));
    }

    // --- audits ---------------------------------------------------------------------------------

    @Test
    void anAuditIsPaidThenCompletedWithItsResult() {
        buy("DXB");
        open("DXB", "LHR"); // n = 1 at the hub

        AuditView requested = audit("DXB", "JFK");

        assertThat(requested.status()).isEqualTo(AuditStatus.PENDING_PAYMENT);
        assertThat(requested.cost()).isEqualTo(50_000); // 5 stars
        assertThat(requested.result()).isNull();
        assertThat(events.ofType(AuditPaymentRequested.class)).singleElement()
                .satisfies(p -> assertThat(p.requestId()).isEqualTo(debitOf(requested)));
        open("DXB", "CDG"); // n = 2 by the time the fee is confirmed
        events.published.clear();

        assertThat(debited(debitOf(requested))).isEqualTo(Outcome.OPENED);

        AuditView done = getAudits.getAudit(player, requested.auditId());
        assertThat(done.status()).isEqualTo(AuditStatus.COMPLETED);
        assertThat(done.completedAt()).isEqualTo(T0);
        AuditResult result = done.result();
        assertThat(result.routeCategory()).isEqualTo(9);
        assertThat(result.trafficStars()).isEqualTo(5);
        assertThat(result.taxPerFlight()).isEqualTo(3_600);
        assertThat(result.demand().total()).isPositive();
        assertThat(result.quote().routesOpenedAtHub()).isEqualTo(2); // the quote at confirmation time
        assertThat(result.quote().discountPercent()).isEqualTo(51);
        assertThat(result.quote()).isEqualTo(quoteRoute.quote(player, new Iata("DXB"), new Iata("JFK")).quote());
        assertThat(events.published).isEmpty(); // audits publish nothing
        assertThat(audits.locks).contains("request:" + debitOf(requested));
    }

    @Test
    void anAuditNeedsAHubAndObeysTheRouteRules() {
        assertThatThrownBy(() -> audit("DXB", "LHR")).isInstanceOf(HubRequiredException.class);
        buy("DXB");
        assertThatThrownBy(() -> audit("DXB", "SHJ")).isInstanceOf(TooCloseException.class);
        assertThatThrownBy(() -> audit("DXB", "DXB")).isInstanceOf(SameAirportException.class);
        assertThatThrownBy(() -> audit("DXB", "XXX")).isInstanceOf(AirportNotFoundException.class);
        assertThat(audits.size()).isZero();
    }

    @Test
    void aRejectedAuditIsCancelledWithoutAResult() {
        buy("DXB");
        AuditView requested = audit("DXB", "LHR");

        assertThat(rejected(debitOf(requested))).isEqualTo(Outcome.CANCELLED);

        AuditView cancelled = getAudits.getAudit(player, requested.auditId());
        assertThat(cancelled.status()).isEqualTo(AuditStatus.CANCELLED);
        assertThat(cancelled.cancelReason()).isEqualTo("wallet.insufficient_funds");
        assertThat(cancelled.result()).isNull();
    }

    @Test
    void theJobBatchCancelsOverdueHubsAndAuditsKindByKind() {
        buy("DXB");
        HubView lhr = buy("LHR");
        AuditView requested = audit("DXB", "JFK");
        clock.advance(TIMEOUT);
        events.published.clear();

        assertThat(timeout.cancelOverdueBatch(OverduePayment.Kind.HUB, 25)).isEqualTo(new OverdueBatch(1, 1));
        assertThat(timeout.cancelOverdueBatch(OverduePayment.Kind.AUDIT, 25)).isEqualTo(new OverdueBatch(1, 1));
        assertThat(timeout.cancelOverdueBatch(OverduePayment.Kind.HUB, 25)).isEqualTo(new OverdueBatch(0, 0));

        assertThat(getHubs.getHub(player, lhr.hubId()).cancelReason()).isEqualTo("network.payment_timeout");
        assertThat(getAudits.getAudit(player, requested.auditId()).cancelReason()).isEqualTo("network.payment_timeout");
        assertThat(events.ofType(HubPurchaseCancelled.class)).hasSize(1);
    }

    @Test
    void anUnpaidAuditTimesOutAndALatePaymentIsRefunded() {
        buy("DXB");
        AuditView requested = audit("DXB", "LHR");
        clock.advance(TIMEOUT);
        OverduePayment overdue = new OverduePayment(OverduePayment.Kind.AUDIT, requested.auditId().value());
        assertThat(timeout.overduePayments()).containsExactly(overdue);

        assertThat(timeout.cancelIfOverdue(overdue)).isTrue();
        assertThat(debited(debitOf(requested))).isEqualTo(Outcome.REFUND_REQUESTED);
        assertThat(debited(debitOf(requested))).isEqualTo(Outcome.NO_CHANGE);

        assertThat(getAudits.getAudit(player, requested.auditId()).cancelReason()).isEqualTo("network.payment_timeout");
        assertThat(events.ofType(AuditRefundRequested.class)).singleElement()
                .satisfies(r -> assertThat(r.amount().amount()).isEqualTo(requested.cost()));
    }

    @Test
    void auditsAreListedNewestFirstAndFiltered() {
        buy("DXB");
        AuditView first = audit("DXB", "LHR");
        clock.advance(Duration.ofSeconds(1));
        AuditView second = audit("DXB", "JFK");
        clock.advance(Duration.ofSeconds(1));
        AuditView repeat = audit("DXB", "LHR"); // repeating costs again

        assertThat(getAudits.listAudits(player, null, null)).extracting(AuditView::auditId)
                .containsExactly(repeat.auditId(), second.auditId(), first.auditId());
        assertThat(getAudits.listAudits(player, new Iata("DXB"), new Iata("LHR"))).extracting(AuditView::auditId)
                .containsExactly(repeat.auditId(), first.auditId());
        assertThat(getAudits.listAudits(player, null, new Iata("JFK"))).hasSize(1);
        assertThat(events.ofType(AuditPaymentRequested.class)).hasSize(3);
    }

    @Test
    void anotherPlayersAuditIsNotFound() {
        buy("DXB");
        AuditView requested = audit("DXB", "LHR");
        PlayerId stranger = new PlayerId(UUID.randomUUID());

        assertThatThrownBy(() -> getAudits.getAudit(stranger, requested.auditId()))
                .isInstanceOf(AuditNotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "network.audit_not_found");
        assertThatThrownBy(() -> getAudits.getAudit(player, AuditId.newId())).isInstanceOf(AuditNotFoundException.class);
        assertThat(getAudits.listAudits(stranger, null, null)).isEmpty();
        // and a stranger's answer to it is ignored
        assertThat(handleAnswer.handle(WalletAnswerCommand.debited(UUID.randomUUID(), debitOf(requested), stranger)))
                .isEqualTo(Outcome.UNKNOWN_REQUEST);
    }

    @Test
    void closedRoutesCountForTheDiscountAndCancelledOnesDoNot() {
        assertThat(RouteStatus.CLOSED.countsTowardsHubDiscount()).isTrue();
        assertThat(RouteStatus.CANCELLED.countsTowardsHubDiscount()).isFalse();
    }
}
