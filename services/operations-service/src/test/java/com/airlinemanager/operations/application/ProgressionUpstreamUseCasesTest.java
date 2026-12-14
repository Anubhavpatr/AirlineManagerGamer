package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.CharacteristicAllocatedFact;
import com.airlinemanager.operations.application.port.in.LoanEventFact;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.domain.event.DailyResultSettled;
import com.airlinemanager.operations.domain.exception.SpendingChangeCooldownException;
import com.airlinemanager.operations.domain.exception.SpendingOutOfRangeException;
import com.airlinemanager.operations.domain.model.Characteristic;
import com.airlinemanager.operations.domain.model.DailyResult;
import com.airlinemanager.operations.domain.model.LoanCharge;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief, B1, B3, B4 with in-memory fakes: loan charges, the spending level, allocated points. */
class ProgressionUpstreamUseCasesTest {

    private final OperationsHarness h = new OperationsHarness();
    private final UUID loan = UUID.randomUUID();

    /** Route opened and aircraft assigned Monday 09:00 (game = real at speed 1 from Monday 00:00). */
    private void flyingFromMonday() {
        h.clock.now = OperationsHarness.REAL_START.plus(Duration.ofHours(9));
        h.openRoute(ROUTE, PLAYER);
        h.assign(AIRCRAFT, PLAYER, ROUTE, new Seats(100, 0, 0), 100, TWICE_A_WEEK);
    }

    private ReplicateLoanChargesUseCase.Outcome loanEvent(UUID eventId, LoanCharge.LoanEvent event, Long weekly,
                                                          Instant at) {
        return h.replicateLoans.loanEvent(new LoanEventFact(eventId, event, loan, PLAYER, weekly, at));
    }

    private DailyResult settled(int dayOffset) {
        return h.results.on(PLAYER, MONDAY.plusDays(dayOffset)).orElseThrow();
    }

    @Test
    void theDailyChargeFollowsALoanDisbursedRepaidInPartAndClosed() {
        flyingFromMonday();
        Instant t = h.clock.instant();
        UUID disbursed = UUID.randomUUID();
        assertThat(loanEvent(disbursed, LoanCharge.LoanEvent.DISBURSED, 12_708L, t))
                .isEqualTo(ReplicateLoanChargesUseCase.Outcome.INSERTED);
        assertThat(loanEvent(disbursed, LoanCharge.LoanEvent.DISBURSED, 12_708L, t))
                .isEqualTo(ReplicateLoanChargesUseCase.Outcome.DUPLICATE_EVENT);
        h.advance(Duration.ofHours(16)); // Tuesday 01:00
        h.settleAll(PLAYER);
        DailyResult monday = settled(0);
        assertThat(monday.loanCharges()).isEqualTo(1_815); // floor(12,708 / 7)
        assertThat(monday.netAmount()).isEqualTo(16_800); // the wallet still moves the profit
        assertThat(monday.structuralProfit()).isEqualTo(16_800 - 1_815);

        assertThat(loanEvent(UUID.randomUUID(), LoanCharge.LoanEvent.TERMS_CHANGED, 7_500L, t.plusSeconds(60)))
                .isEqualTo(ReplicateLoanChargesUseCase.Outcome.UPDATED);
        assertThat(loanEvent(UUID.randomUUID(), LoanCharge.LoanEvent.TERMS_CHANGED, 9_999L, t.plusSeconds(30)))
                .isEqualTo(ReplicateLoanChargesUseCase.Outcome.NO_CHANGE); // older
        h.advance(Duration.ofDays(1));
        h.settleAll(PLAYER);
        assertThat(settled(1).loanCharges()).isEqualTo(1_071); // floor(7,500 / 7)
        assertThat(settled(1).structuralProfit()).isEqualTo(-1_071); // no flights on Tuesday

        assertThat(loanEvent(UUID.randomUUID(), LoanCharge.LoanEvent.REPAID, null, t.plusSeconds(120)))
                .isEqualTo(ReplicateLoanChargesUseCase.Outcome.UPDATED);
        h.advance(Duration.ofDays(1));
        h.settleAll(PLAYER);
        assertThat(settled(2).loanCharges()).isZero();
        assertThat(h.events.of(DailyResultSettled.class)).filteredOn(e -> e.gameDay().equals(MONDAY.plusDays(1)))
                .singleElement().satisfies(e -> {
                    assertThat(e.loanCharges()).isEqualTo(1_071);
                    assertThat(e.structuralProfit()).isEqualTo(-1_071);
                });
    }

    @Test
    void aDefaultedLoanIsStillChargedAndOtherPlayersLoansAreNot() {
        flyingFromMonday();
        Instant t = h.clock.instant();
        loanEvent(UUID.randomUUID(), LoanCharge.LoanEvent.DISBURSED, 7_000L, t);
        loanEvent(UUID.randomUUID(), LoanCharge.LoanEvent.DEFAULTED, null, t.plusSeconds(10));
        h.replicateLoans.loanEvent(new LoanEventFact(UUID.randomUUID(), LoanCharge.LoanEvent.DISBURSED,
                UUID.randomUUID(), OTHER_PLAYER, 70_000L, t));
        h.advance(Duration.ofHours(16));
        h.settleAll(PLAYER);
        assertThat(settled(0).loanCharges()).isEqualTo(1_000);
    }

    @Test
    void aSpendingChangeAppliesFromTheNextGameDayAndWaitsAGameDay() {
        flyingFromMonday(); // Monday 09:00
        assertThatThrownBy(() -> h.changeSpending.changeSpendingLevel(PLAYER, 600))
                .isInstanceOf(SpendingOutOfRangeException.class);
        h.changeSpending.changeSpendingLevel(PLAYER, -100);
        assertThat(h.spending.locks).containsExactly("row:" + PLAYER, "advisory:" + PLAYER, "row:" + PLAYER);
        assertThatThrownBy(() -> h.changeSpending.changeSpendingLevel(PLAYER, 0))
                .isInstanceOfSatisfying(SpendingChangeCooldownException.class, e -> assertThat(e.changeableAt())
                        .isEqualTo(Instant.parse("2026-12-15T09:00:00Z")));
        var view = h.getCharacteristics.characteristics(PLAYER);
        assertThat(view.gameDay()).isEqualTo(MONDAY);
        assertThat(view.spendingLevel().value()).isEqualTo(-100);
        assertThat(view.spendingChangeableAt()).isEqualTo(Instant.parse("2026-12-15T09:00:00Z"));
        assertThat(view.effects().spending().value()).isZero(); // in force from Tuesday

        h.advance(Duration.ofHours(16 + 48)); // Thursday 01:00: Monday to Wednesday complete
        h.settleAll(PLAYER);
        assertThat(settled(0).costs()).isEqualTo(9_200);
        assertThat(settled(0).revenue()).isEqualTo(26_000);
        // Wednesday at level −100: costs × 0.99; EXTRAS 600 → 0.80 per passenger and leg on 200 passengers
        assertThat(settled(2).costs()).isEqualTo(9_108);
        assertThat(settled(2).revenue()).isEqualTo(26_160);
        h.changeSpending.changeSpendingLevel(PLAYER, 200); // a game day later: allowed
        assertThat(h.spending.rows).hasSize(2);
    }

    @Test
    void anAllocationReachesTheCharacteristicsAndNeverDecreases() {
        flyingFromMonday();
        UUID event = UUID.randomUUID();
        assertThat(h.replicateAllocations.pointsAllocated(new CharacteristicAllocatedFact(event, PLAYER,
                Characteristic.COMFORT, 40, h.clock.instant()))).isEqualTo(ReplicateAllocationsUseCase.Outcome.APPLIED);
        assertThat(h.replicateAllocations.pointsAllocated(new CharacteristicAllocatedFact(event, PLAYER,
                Characteristic.COMFORT, 40, h.clock.instant())))
                .isEqualTo(ReplicateAllocationsUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.replicateAllocations.pointsAllocated(new CharacteristicAllocatedFact(UUID.randomUUID(), PLAYER,
                Characteristic.COMFORT, 30, h.clock.instant()))).isEqualTo(ReplicateAllocationsUseCase.Outcome.NO_CHANGE);
        var view = h.getCharacteristics.characteristics(PLAYER);
        assertThat(view.researchPoints()).containsEntry(Characteristic.COMFORT, 40)
                .containsEntry(Characteristic.EXTRAS, 0).doesNotContainKey(Characteristic.SAFETY);
        assertThat(view.values().of(Characteristic.COMFORT)).isEqualTo(40); // economy only today: 0 + 0 + 40
        assertThat(view.values().of(Characteristic.SAFETY)).isEqualTo(500);
    }
}
