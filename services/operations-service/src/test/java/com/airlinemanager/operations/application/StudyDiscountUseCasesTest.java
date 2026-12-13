package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.in.StudyDiscountFact;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.domain.model.AirportSnapshot;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.Iata;
import com.airlinemanager.operations.domain.model.MarketSize;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static org.assertj.core.api.Assertions.assertThat;

/** Round 8 (brief section C.2, ADR 0028): discounts from research and the discounted study fees, with fakes. */
class StudyDiscountUseCasesTest {

    static final Instant T1 = Instant.parse("2026-12-14T10:00:00Z");

    private final OperationsHarness h = new OperationsHarness();

    ApplyStudyDiscountsUseCase.Outcome completed(UUID eventId, Long audit, Long simulation, Instant at) {
        return h.applyDiscounts.researchCompleted(new StudyDiscountFact(eventId, PLAYER, at, audit, simulation));
    }

    StudyView audit() {
        h.airports.byIata.put(new Iata("AAA"), new AirportSnapshot(new Iata("AAA"), 0, 0, 2, new MarketSize(10)));
        h.airports.byIata.put(new Iata("BBB"), new AirportSnapshot(new Iata("BBB"), 0, 9, 5, new MarketSize(10)));
        return h.requestAudit.requestAudit(PLAYER, new Iata("AAA"), new Iata("BBB"));
    }

    @Test
    void anAuditIsChargedWithThePlayersAuditDiscount() {
        assertThat(completed(UUID.randomUUID(), 20L, null, T1)).isEqualTo(ApplyStudyDiscountsUseCase.Outcome.APPLIED);
        StudyView view = audit();
        assertThat(view.study().baseCost()).isEqualTo(50_000);
        assertThat(view.study().discountPercent()).isEqualTo(20);
        assertThat(view.study().cost()).isEqualTo(40_000);
    }

    @Test
    void aSimulationIsChargedWithThePlayersSimulationDiscount() {
        h.openRoute(ROUTE, PLAYER);
        completed(UUID.randomUUID(), 10L, 30L, T1);
        StudyView view = h.requestSimulation.requestSimulation(PLAYER, ROUTE, new Fares(100, 300, 500));
        assertThat(view.study().baseCost()).isEqualTo(5_000);
        assertThat(view.study().discountPercent()).isEqualTo(30);
        assertThat(view.study().cost()).isEqualTo(3_500);
    }

    @Test
    void anotherPlayerOrNoResearchPaysTheFullFee() {
        completed(UUID.randomUUID(), 40L, 60L, T1);
        h.airports.byIata.put(new Iata("AAA"), new AirportSnapshot(new Iata("AAA"), 0, 0, 2, new MarketSize(10)));
        h.airports.byIata.put(new Iata("BBB"), new AirportSnapshot(new Iata("BBB"), 0, 9, 5, new MarketSize(10)));
        StudyView other = h.requestAudit.requestAudit(OTHER_PLAYER, new Iata("AAA"), new Iata("BBB"));
        assertThat(other.study().cost()).isEqualTo(50_000);
        assertThat(other.study().discountPercent()).isZero();
    }

    @Test
    void redeliveriesSmallerTotalsAndOlderEventsNeverLowerADiscount() {
        UUID event = UUID.randomUUID();
        completed(event, 30L, null, T1.plusSeconds(60));
        assertThat(completed(event, 30L, null, T1.plusSeconds(60)))
                .isEqualTo(ApplyStudyDiscountsUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(completed(UUID.randomUUID(), 10L, null, T1)).isEqualTo(ApplyStudyDiscountsUseCase.Outcome.NO_CHANGE);
        assertThat(completed(UUID.randomUUID(), 20L, null, T1.plusSeconds(120)))
                .isEqualTo(ApplyStudyDiscountsUseCase.Outcome.NO_CHANGE);
        assertThat(audit().study().discountPercent()).isEqualTo(30);
    }
}
