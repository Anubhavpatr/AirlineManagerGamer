package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.PayrollRateFact;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.Seats;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.AIRCRAFT;
import static com.airlinemanager.operations.domain.Fixtures.MONDAY;
import static com.airlinemanager.operations.domain.Fixtures.OTHER_PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.PLAYER;
import static com.airlinemanager.operations.domain.Fixtures.ROUTE;
import static com.airlinemanager.operations.domain.Fixtures.TWICE_A_WEEK;
import static org.assertj.core.api.Assertions.assertThat;

/** Round 10 brief, B1 with in-memory fakes: the payroll replica and the payroll on the daily result. */
class PayrollUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();

    private void flyingFromMonday() {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9));
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
    }

    private ReplicatePayrollRateUseCase.Outcome changed(UUID eventId, PlayerId player, long payroll, Instant at) {
        return h.replicatePayroll.workforceChanged(new PayrollRateFact(eventId, player, payroll, at));
    }

    private DailyResult settled(int dayOffset) {
        return h.results.on(PLAYER, MONDAY.plusDays(dayOffset)).orElseThrow();
    }

    @Test
    void theNewerChangeWinsAndARedeliveryIsADuplicate() {
        Instant t = Instant.parse("2026-12-14T10:00:00Z");
        UUID first = UUID.randomUUID();
        assertThat(changed(first, PLAYER, 3_840, t)).isEqualTo(ReplicatePayrollRateUseCase.Outcome.INSERTED);
        assertThat(changed(first, PLAYER, 3_840, t)).isEqualTo(ReplicatePayrollRateUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(changed(UUID.randomUUID(), PLAYER, 4_000, t.plusSeconds(60)))
                .isEqualTo(ReplicatePayrollRateUseCase.Outcome.UPDATED);
        assertThat(changed(UUID.randomUUID(), PLAYER, 100, t.plusSeconds(30)))
                .isEqualTo(ReplicatePayrollRateUseCase.Outcome.NO_CHANGE); // older
        assertThat(changed(UUID.randomUUID(), PLAYER, 999, t.plusSeconds(60)))
                .isEqualTo(ReplicatePayrollRateUseCase.Outcome.NO_CHANGE); // same instant
        assertThat(h.payrollRates.rows.get(PLAYER).dailyPayroll()).isEqualTo(4_000);
    }

    @Test
    void settlementStoresThePayrollAndSubtractsItFromTheStructuralProfit() {
        flyingFromMonday();
        changed(UUID.randomUUID(), PLAYER, 3_840, h.clock.instant());
        changed(UUID.randomUUID(), OTHER_PLAYER, 99_999, h.clock.instant());
        h.advance(Duration.ofHours(16));
        h.settleAll(PLAYER);
        DailyResult monday = settled(0);
        assertThat(monday.payroll()).isEqualTo(3_840);
        assertThat(monday.structuralProfit()).isEqualTo(monday.profit() - monday.loanCharges() - 3_840);
        assertThat(monday.netAmount()).isEqualTo(monday.profit()); // the wallet still moves the profit only
    }

    @Test
    void withoutAReplicatedPayrollTheDayHasNone() {
        flyingFromMonday();
        h.advance(Duration.ofHours(16));
        h.settleAll(PLAYER);
        assertThat(settled(0).payroll()).isZero();
        assertThat(settled(0).structuralProfit()).isEqualTo(settled(0).profit());
    }
}
