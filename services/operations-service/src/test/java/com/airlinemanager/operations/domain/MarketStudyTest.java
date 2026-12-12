package com.airlinemanager.operations.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.operations.domain.event.StudyPaymentRequested;
import com.airlinemanager.operations.domain.event.StudyRefundRequested;
import com.airlinemanager.operations.domain.exception.FareOutOfRangeException;
import com.airlinemanager.operations.domain.exception.RouteClosedException;
import com.airlinemanager.operations.domain.exception.SameAirportException;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PaymentOutcome;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyKind;
import com.airlinemanager.operations.domain.model.StudyResult;
import com.airlinemanager.operations.domain.model.StudyStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY_10;
import static com.airlinemanager.operations.domain.Fixtures.NOW;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PRICING;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.openMarket;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketStudyTest {

    private static final Fares FARES = new Fares(120, 338, 585);
    private static final Duration TIMEOUT = Duration.ofMinutes(10);

    private static final AirportSnapshot ORIGIN = new AirportSnapshot(new Iata("AAA"), 0, 0, 4, new MarketSize(10));
    /** 9° of longitude on the equator: 1,001 km. */
    private static final AirportSnapshot DESTINATION = new AirportSnapshot(new Iata("BBB"), 0, 9, 3, new MarketSize(10));

    private MarketStudy simulation() {
        return MarketStudy.requestSimulation(StudyId.newId(), openMarket(MONDAY_10), FARES, DEMAND, PRICING,
                RequestId.newId(), NOW);
    }

    @Test
    void aSimulationWaitsForItsFee() {
        MarketStudy study = simulation();
        assertThat(study.kind()).isEqualTo(StudyKind.SIMULATION);
        assertThat(study.routeId()).contains(ROUTE);
        assertThat(study.status()).isEqualTo(StudyStatus.PENDING_PAYMENT);
        assertThat(study.cost()).isEqualTo(5000);
        assertThat(study.result()).isEmpty();
        assertThat(study.ageGameDays(MONDAY)).isEmpty();
        assertThat(study.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StudyPaymentRequested.class, e -> {
            assertThat(e.amount()).isEqualTo(5000);
            assertThat(e.requestId()).isEqualTo(study.debitRequestId());
            assertThat(e.playerId()).isEqualTo(PLAYER);
        });
    }

    @Test
    void thePaidSimulationTakesItsResultAtPayment() {
        MarketStudy study = simulation();
        assertThat(study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW))
                .isEqualTo(PaymentOutcome.SETTLED);
        assertThat(study.status()).isEqualTo(StudyStatus.COMPLETED);
        assertThat(study.gameDay()).contains(MONDAY);
        assertThat(study.ageGameDays(MONDAY.plusDays(3))).contains(3L);
        assertThat(study.result()).get().isInstanceOfSatisfying(StudyResult.Simulation.class,
                r -> assertThat(r.estimate().fares()).isEqualTo(FARES));
        assertThat(study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW))
                .isEqualTo(PaymentOutcome.NO_CHANGE);
    }

    @Test
    void aRefusedFeeCancelsTheStudy() {
        MarketStudy study = simulation();
        assertThat(study.rejectPayment(study.debitRequestId(), "wallet.insufficient_funds", NOW))
                .isEqualTo(PaymentOutcome.REJECTED);
        assertThat(study.status()).isEqualTo(StudyStatus.CANCELLED);
        assertThat(study.cancelReason()).contains("wallet.insufficient_funds");
    }

    @Test
    void anUnansweredFeeTimesOutAndALatePaymentIsRefundedOnce() {
        MarketStudy study = simulation();
        study.pullDomainEvents();
        assertThat(study.cancelIfPaymentOverdue(NOW.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(study.cancelIfPaymentOverdue(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(study.cancelReason()).contains(MarketStudy.PAYMENT_TIMEOUT);

        assertThat(study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW))
                .isEqualTo(PaymentOutcome.REFUND_REQUESTED);
        assertThat(study.status()).isEqualTo(StudyStatus.CANCELLED);
        assertThat(study.pullDomainEvents()).singleElement().isInstanceOfSatisfying(StudyRefundRequested.class, e -> {
            assertThat(e.amount()).isEqualTo(5000);
            assertThat(e.refundRequestId()).isEqualTo(study.refundRequestId().orElseThrow());
        });
        assertThat(study.confirmPayment(study.debitRequestId(), ESTIMATOR, List.of(), MONDAY, NOW))
                .isEqualTo(PaymentOutcome.NO_CHANGE);
        assertThat(study.pullDomainEvents()).isEmpty();
    }

    @Test
    void aSimulationNeedsAnOpenRouteAndFaresInBounds() {
        RouteMarket closed = openMarket(MONDAY_10);
        closed.close(MONDAY_10);
        assertThatThrownBy(() -> MarketStudy.requestSimulation(StudyId.newId(), closed, FARES, DEMAND, PRICING,
                RequestId.newId(), NOW)).isInstanceOf(RouteClosedException.class);
        assertThatThrownBy(() -> MarketStudy.requestSimulation(StudyId.newId(), openMarket(MONDAY_10),
                new Fares(1, 338, 585), DEMAND, PRICING, RequestId.newId(), NOW))
                .isInstanceOf(FareOutOfRangeException.class);
    }

    @Test
    void anAuditCostsPerStarOfTheDestinationAndShowsTheIdealFares() {
        MarketStudy audit = MarketStudy.requestAudit(StudyId.newId(), PLAYER, ORIGIN, DESTINATION, PRICING,
                RequestId.newId(), NOW);
        assertThat(audit.cost()).isEqualTo(30000);
        assertThat(audit.terms().distanceKm()).isEqualTo(1001);
        assertThat(audit.routeId()).isEmpty();

        audit.confirmPayment(audit.debitRequestId(), ESTIMATOR, null, MONDAY, NOW);

        StudyResult.Audit result = (StudyResult.Audit) audit.result().orElseThrow();
        assertThat(result.distanceKm()).isEqualTo(1001);
        assertThat(result.classes().economy())
                .isEqualTo(new StudyResult.AuditFigures(130, 6000, 857, 2L * 6000 * 130));
        assertThat(result.classes().business().idealFare()).isEqualTo(338);
    }

    @Test
    void anAuditNeedsTwoAirports() {
        assertThatThrownBy(() -> MarketStudy.requestAudit(StudyId.newId(), PLAYER, ORIGIN, ORIGIN, PRICING,
                RequestId.newId(), NOW)).isInstanceOf(SameAirportException.class);
    }

    @Test
    void anAnswerToAnotherRequestIsRefused() {
        MarketStudy study = simulation();
        assertThatThrownBy(() -> study.confirmPayment(RequestId.newId(), ESTIMATOR, List.of(), MONDAY, NOW))
                .isInstanceOf(InvariantViolationException.class);
    }
}
