package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.MarketView;
import com.airlinemanager.operations.application.port.in.OverdueBatch;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.domain.event.FaresChanged;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;
import com.airlinemanager.operations.domain.exception.AirportNotFoundException;
import com.airlinemanager.operations.domain.exception.FareChangeCooldownException;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.exception.SameAirportException;
import com.airlinemanager.operations.domain.exception.StudyNotFoundException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.StudyResult;
import com.airlinemanager.operations.domain.model.StudyStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketAndStudyUseCasesTest {

    private static final Fares CHEAPER = new Fares(100, 300, 500);

    private final OperationsHarness h = new OperationsHarness();

    @Test
    void theMarketListShowsOpenRoutesWithTheirAircraft() {
        h.openRoute(ROUTE, PLAYER);
        h.openRoute(OTHER_ROUTE, PLAYER);
        h.closeRoute(OTHER_ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);

        assertThat(h.getMarkets.listMarkets(PLAYER)).singleElement().satisfies(v -> {
            assertThat(v.routeId()).isEqualTo(ROUTE);
            assertThat(v.estimate().estimatedDailyProfit()).isEqualTo(4800);
            assertThat(v.estimate().aircraft()).hasSize(1);
        });
        assertThat(h.getMarkets.listMarkets(OTHER_PLAYER)).isEmpty();
        assertThatThrownBy(() -> h.getMarkets.getMarket(OTHER_PLAYER, ROUTE)).isInstanceOf(RouteMarketNotFoundException.class);
        assertThatThrownBy(() -> h.getMarkets.getMarket(PLAYER, OTHER_ROUTE)).isInstanceOf(RouteMarketNotFoundException.class);
    }

    @Test
    void changingFaresIsAnnouncedAndThenCoolsDownInGameTime() {
        h.openRoute(ROUTE, PLAYER);

        MarketView view = h.changeFares.changeFares(PLAYER, ROUTE, CHEAPER);

        assertThat(view.estimate().fares()).isEqualTo(CHEAPER);
        assertThat(view.faresChangeableAt()).isEqualTo(h.gameNow().plus(Duration.ofDays(1)));
        assertThat(h.events.of(FaresChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.effectiveFromGameDay()).isEqualTo(MONDAY.plusDays(1)));
        assertThatThrownBy(() -> h.changeFares.changeFares(PLAYER, ROUTE, new Fares(130, 338, 585)))
                .isInstanceOf(FareChangeCooldownException.class);
        h.changeFares.changeFares(PLAYER, ROUTE, CHEAPER); // same fares: no-op, no error
        assertThat(h.events.of(FaresChanged.class)).hasSize(1);
        assertThatThrownBy(() -> h.changeFares.changeFares(OTHER_PLAYER, ROUTE, CHEAPER))
                .isInstanceOf(RouteMarketNotFoundException.class);
    }

    @Test
    void aPaidSimulationCompletesWithItsEstimate() {
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);

        StudyView requested = h.requestSimulation.requestSimulation(PLAYER, ROUTE, CHEAPER);

        MarketStudy study = requested.study();
        assertThat(study.status()).isEqualTo(StudyStatus.PENDING_PAYMENT);
        assertThat(requested.result()).isNull();
        assertThat(h.events.of(StudyPaymentRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(5000));

        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBITED, study.debitRequestId(), PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.STUDY_COMPLETED);

        h.advance(Duration.ofDays(2));
        StudyView done = h.getStudy.getStudy(PLAYER, study.id());
        assertThat(done.gameDay()).isEqualTo(MONDAY);
        assertThat(done.ageGameDays()).isEqualTo(2L);
        assertThat(done.result()).isInstanceOfSatisfying(StudyResult.Simulation.class,
                r -> assertThat(r.estimate().aircraft()).hasSize(1));
        assertThatThrownBy(() -> h.getStudy.getStudy(OTHER_PLAYER, study.id())).isInstanceOf(StudyNotFoundException.class);
    }

    @Test
    void aRefusedFeeCancelsTheSimulation() {
        h.openRoute(ROUTE, PLAYER);
        MarketStudy study = h.requestSimulation.requestSimulation(PLAYER, ROUTE, CHEAPER).study();
        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBIT_REJECTED, study.debitRequestId(),
                PLAYER))).isEqualTo(HandleWalletAnswerUseCase.Outcome.STUDY_CANCELLED);
        assertThat(study.status()).isEqualTo(StudyStatus.CANCELLED);
    }

    @Test
    void anUnpaidStudyTimesOutAndALateDebitIsRefunded() {
        h.openRoute(ROUTE, PLAYER);
        MarketStudy study = h.requestSimulation.requestSimulation(PLAYER, ROUTE, CHEAPER).study();

        h.advance(Duration.ofMinutes(9));
        assertThat(h.studyTimeout.cancelOverdueBatch(25)).isEqualTo(new OverdueBatch(0, 0));
        h.advance(Duration.ofMinutes(1));
        assertThat(h.studyTimeout.cancelOverdueBatch(25)).isEqualTo(new OverdueBatch(1, 1));
        assertThat(study.cancelReason()).contains(MarketStudy.PAYMENT_TIMEOUT);

        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBITED, study.debitRequestId(), PLAYER)))
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.REFUND_REQUESTED);
        assertThat(h.events.of(StudyRefundRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(5000));
        assertThat(h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.CREDITED,
                study.refundRequestId().orElseThrow(), PLAYER))).as("the refund's own credit")
                .isEqualTo(HandleWalletAnswerUseCase.Outcome.UNKNOWN_REQUEST);
    }

    @Test
    void anAuditReadsTheAirportsOutsideTheTransactionAndChargesPerStar() {
        h.airports.byIata.put(new Iata("AAA"), new AirportSnapshot(new Iata("AAA"), 0, 0, 2, new MarketSize(10)));
        h.airports.byIata.put(new Iata("BBB"), new AirportSnapshot(new Iata("BBB"), 0, 9, 5, new MarketSize(10)));

        StudyView audit = h.requestAudit.requestAudit(PLAYER, new Iata("AAA"), new Iata("BBB"));

        assertThat(audit.study().cost()).isEqualTo(50000);
        assertThat(h.airports.calls).isEqualTo(2);
        h.walletAnswers.handle(h.answer(WalletAnswerCommand.Kind.DEBITED, audit.study().debitRequestId(), PLAYER));
        assertThat(h.getStudy.getStudy(PLAYER, audit.study().id()).result()).isInstanceOf(StudyResult.Audit.class);
    }

    @Test
    void anAuditNeedsTwoKnownAirports() {
        assertThatThrownBy(() -> h.requestAudit.requestAudit(PLAYER, new Iata("AAA"), new Iata("AAA")))
                .isInstanceOf(SameAirportException.class);
        assertThat(h.airports.calls).isZero();
        assertThatThrownBy(() -> h.requestAudit.requestAudit(PLAYER, new Iata("AAA"), new Iata("ZZZ")))
                .isInstanceOf(AirportNotFoundException.class);
        assertThat(h.studies.byId).isEmpty();
    }
}
