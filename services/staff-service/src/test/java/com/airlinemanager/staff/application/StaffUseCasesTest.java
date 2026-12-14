package com.airlinemanager.staff.application;

import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.staff.application.port.in.PayPayrollUseCase.DayOutcome;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.PayrollPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.HiringNotFoundException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.JobRules;
import com.airlinemanager.staff.domain.model.PayrollDayStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffRequestIds;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 10 brief, A, with in-memory fakes: assets, hiring saga, retirement, payroll. */
class StaffUseCasesTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final PlayerId OTHER = PlayerId.of("77777777-7777-7777-7777-777777777777");
    static final String HUB = "DXB";
    static final String ROUTE = "0b8f6a7e-1111-2222-3333-444455556666";
    static final String AIRCRAFT = "0b8f6a7e-aaaa-bbbb-cccc-444455556666";
    static final LocalDate MONDAY = LocalDate.parse("2031-01-06");

    final StaffHarness h = new StaffHarness();

    WorkforceChanged lastChange() {
        List<WorkforceChanged> all = h.events.of(WorkforceChanged.class);
        assertThat(all).isNotEmpty();
        return all.getLast();
    }

    /** Hub (25) + 1,499 km route (6) + 150-seat aircraft (3 + 5 = 8): 39 jobs. */
    void staffed() {
        h.open(PLAYER, AssetKind.HUB, HUB, JobRules.hubJobs());
        h.open(PLAYER, AssetKind.ROUTE, ROUTE, JobRules.routeJobs(1_499));
        h.open(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT, JobRules.aircraftJobs(150, 0, 0));
    }

    HiringRequest hired(int workers) {
        staffed();
        HiringRequest hiring = h.hire.hire(PLAYER, workers);
        h.answer(PLAYER, WalletAnswer.DEBITED, hiring.requestId());
        h.events.clear();
        return hiring;
    }

    // --- assets ----------------------------------------------------------------------------------------

    @Test
    void openingAndClosingAssetsPublishesTheRightPayroll() {
        assertThat(h.open(PLAYER, AssetKind.HUB, HUB, 25)).isEqualTo(RecordAssetUseCase.Outcome.APPLIED);
        assertThat(lastChange().dailyPayroll()).isEqualTo(25 * 120);
        assertThat(h.workforces.locks).containsExactly("row:" + PLAYER, "advisory:" + PLAYER, "row:" + PLAYER);
        assertThat(h.payroll.cursors).containsKey(PLAYER); // the cursor starts with the workforce

        h.open(PLAYER, AssetKind.ROUTE, ROUTE, 7);
        assertThat(lastChange().jobs()).isEqualTo(32);
        h.open(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT, 8);
        assertThat(lastChange().dailyPayroll()).isEqualTo(40 * 120);

        assertThat(h.remove(PLAYER, AssetKind.ROUTE, ROUTE)).isEqualTo(RecordAssetUseCase.Outcome.APPLIED);
        assertThat(lastChange().jobs()).isEqualTo(33);
        assertThat(h.remove(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT)).isEqualTo(RecordAssetUseCase.Outcome.APPLIED);
        assertThat(lastChange().dailyPayroll()).isEqualTo(25 * 120);
        assertThat(lastChange().changedAt()).isEqualTo(h.clock.instant());
        assertThat(h.events.of(WorkforceChanged.class)).hasSize(5);
    }

    @Test
    void repeatsAndRedeliveriesChangeNothing() {
        UUID eventId = UUID.randomUUID();
        AssetFact fact = new AssetFact(eventId, PLAYER, AssetKind.HUB, HUB, 25);
        assertThat(h.recordAsset.assetOpened(fact)).isEqualTo(RecordAssetUseCase.Outcome.APPLIED);
        assertThat(h.recordAsset.assetOpened(fact)).isEqualTo(RecordAssetUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.open(PLAYER, AssetKind.HUB, HUB, 25)).isEqualTo(RecordAssetUseCase.Outcome.ALREADY_KNOWN);
        h.open(PLAYER, AssetKind.ROUTE, ROUTE, 6);
        h.remove(PLAYER, AssetKind.ROUTE, ROUTE);
        assertThat(h.remove(PLAYER, AssetKind.ROUTE, ROUTE)).isEqualTo(RecordAssetUseCase.Outcome.ALREADY_KNOWN);
        assertThat(h.workforces.rows.get(PLAYER).jobs()).isEqualTo(25);
        assertThat(h.events.of(WorkforceChanged.class)).hasSize(3);
    }

    @Test
    void aRemovalBeforeItsOpenLeavesATombstone() {
        assertThat(h.remove(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT)).isEqualTo(RecordAssetUseCase.Outcome.TOMBSTONED);
        assertThat(h.workforces.rows).isEmpty(); // no workforce for a tombstone
        assertThat(h.open(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT, 8)).isEqualTo(RecordAssetUseCase.Outcome.ALREADY_KNOWN);
        assertThat(h.workforces.rows).isEmpty();
        assertThat(h.events.published).isEmpty();
    }

    @Test
    void playersAreSeparate() {
        h.open(PLAYER, AssetKind.HUB, HUB, 25);
        h.open(OTHER, AssetKind.HUB, "LHR", 25);
        assertThat(h.query.workforce(PLAYER).jobs()).isEqualTo(25);
        assertThat(h.query.workforce(OTHER).jobs()).isEqualTo(25);
        assertThat(h.query.workforce(PlayerId.of(UUID.randomUUID().toString()))).satisfies(v -> {
            assertThat(v.jobs()).isZero();
            assertThat(v.pendingHiring()).isEmpty();
        });
    }

    // --- hiring ----------------------------------------------------------------------------------------

    @Test
    void aPaidHiringMakesWorkersPermanent() {
        staffed();
        h.events.clear();
        HiringRequest hiring = h.hire.hire(PLAYER, 10);
        assertThat(h.events.of(HiringPaymentRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(3_000));
        assertThat(h.query.workforce(PLAYER).pendingHiring()).isPresent();
        assertThat(h.query.hiring(PLAYER, hiring.requestId()).status()).isEqualTo(HiringStatus.PAYMENT_PENDING);

        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, hiring.requestId()))
                .isEqualTo(Outcome.applied(AnswerOutcome.HIRED));
        WorkforceView view = h.query.workforce(PLAYER);
        assertThat(view.permanentWorkers()).isEqualTo(10);
        assertThat(view.agencyWorkers()).isEqualTo(29);
        assertThat(view.dailyPayroll()).isEqualTo(29 * 120 + 10 * 60);
        assertThat(lastChange().dailyPayroll()).isEqualTo(view.dailyPayroll());
        assertThat(h.query.hiring(PLAYER, hiring.requestId()).status()).isEqualTo(HiringStatus.HIRED);
        assertThatThrownBy(() -> h.query.hiring(OTHER, hiring.requestId())).isInstanceOf(HiringNotFoundException.class);
    }

    @Test
    void aRejectedHiringChangesNothing() {
        staffed();
        HiringRequest hiring = h.hire.hire(PLAYER, 10);
        h.events.clear();
        assertThat(h.answer(PLAYER, WalletAnswer.DEBIT_REJECTED, hiring.requestId()))
                .isEqualTo(Outcome.applied(AnswerOutcome.HIRING_REJECTED));
        assertThat(h.query.hiring(PLAYER, hiring.requestId()).status()).isEqualTo(HiringStatus.REJECTED);
        assertThat(h.query.workforce(PLAYER).permanentWorkers()).isZero();
        assertThat(h.events.published).isEmpty();
    }

    @Test
    void aTimedOutHiringIsRefundedWhenTheDebitArrivesLate() {
        staffed();
        HiringRequest hiring = h.hire.hire(PLAYER, 10);
        h.events.clear();
        h.advance(StaffHarness.TIMEOUT.minusSeconds(1));
        assertThat(h.timeouts.timeOutBatch(25).handled()).isZero();
        h.advance(Duration.ofSeconds(1));
        assertThat(h.timeouts.timeOutBatch(25).handled()).isEqualTo(1);
        assertThat(h.query.hiring(PLAYER, hiring.requestId()).status()).isEqualTo(HiringStatus.TIMED_OUT);
        assertThat(h.timeouts.timeOutBatch(25).claimed()).isZero();

        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, hiring.requestId()))
                .isEqualTo(Outcome.applied(AnswerOutcome.REFUND_REQUESTED));
        assertThat(h.events.of(StaffRefundRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(3_000);
            assertThat(e.refundRequestId()).isEqualTo(StaffRequestIds.refund(hiring.requestId()));
        });
        assertThat(h.query.workforce(PLAYER).permanentWorkers()).isZero();
        // the refund's credit is not one of our requests
        assertThat(h.answer(PLAYER, WalletAnswer.CREDITED, StaffRequestIds.refund(hiring.requestId())).kind())
                .isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
    }

    @Test
    void aBusyWorkforceIsSkippedByTheTimeoutJob() {
        staffed();
        h.hire.hire(PLAYER, 10);
        h.advance(StaffHarness.TIMEOUT);
        h.workforces.heldElsewhere.add(PLAYER);
        assertThat(h.timeouts.timeOutBatch(25).claimed()).isZero();
    }

    @Test
    void aHiringIsCappedAtTheJobsThereAreWhenTheDebitArrives() {
        staffed(); // 39 agency
        HiringRequest hiring = h.hire.hire(PLAYER, 20);
        h.remove(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT); // 31 agency
        h.remove(PLAYER, AssetKind.ROUTE, ROUTE); // 25 agency
        h.events.clear();
        h.answer(PLAYER, WalletAnswer.DEBITED, hiring.requestId());
        assertThat(h.query.workforce(PLAYER).permanentWorkers()).isEqualTo(20); // 25 agency workers: all 20 fit
        assertThat(h.events.of(StaffRefundRequested.class)).isEmpty();

        HiringRequest second = h.hire.hire(PLAYER, 5);
        h.open(PLAYER, AssetKind.ROUTE, "r2", 0); // unchanged jobs
        assertThatThrownBy(() -> h.hire.hire(PLAYER, 1)).hasMessageContaining("waits for the wallet");
        h.recordAsset.assetRemoved(new AssetFact(UUID.randomUUID(), PLAYER, AssetKind.HUB, HUB, 0)); // 0 jobs
        h.answer(PLAYER, WalletAnswer.DEBITED, second.requestId());
        assertThat(h.query.hiring(PLAYER, second.requestId()).hired()).isZero();
        assertThat(h.events.of(StaffRefundRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(1_500));
    }

    @Test
    void hiringNeedsAgencyWorkers() {
        assertThatThrownBy(() -> h.hire.hire(PLAYER, 1)).isInstanceOf(NotEnoughAgencyWorkersException.class);
        assertThat(h.workforces.rows).isEmpty();
    }

    @Test
    void aDuplicateAnswerIsIgnoredAndAForeignOneUnknown() {
        staffed();
        HiringRequest hiring = h.hire.hire(PLAYER, 10);
        UUID eventId = UUID.randomUUID();
        var debited = new com.airlinemanager.staff.application.port.in.WalletAnswerCommand(eventId,
                WalletAnswer.DEBITED, hiring.requestId(), PLAYER);
        assertThat(h.answers.handle(debited).kind()).isEqualTo(Outcome.Kind.APPLIED);
        assertThat(h.answers.handle(debited).kind()).isEqualTo(Outcome.Kind.DUPLICATE_EVENT);
        assertThat(h.answer(OTHER, WalletAnswer.DEBITED, hiring.requestId()).kind())
                .isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, UUID.randomUUID()).kind())
                .isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
    }

    // --- retirement ------------------------------------------------------------------------------------

    @Test
    void retiringIdleStaffLowersThePayroll() {
        hired(39);
        h.remove(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT); // 31 jobs, 8 idle
        assertThatThrownBy(() -> h.retire.retire(PLAYER, 9)).isInstanceOf(NotEnoughIdleWorkersException.class);
        WorkforceView view = h.retire.retire(PLAYER, 8);
        assertThat(view.permanentWorkers()).isEqualTo(31);
        assertThat(view.idleWorkers()).isZero();
        assertThat(view.dailyPayroll()).isEqualTo(31 * 60);
        assertThat(lastChange().dailyPayroll()).isEqualTo(31 * 60);
        assertThatThrownBy(() -> h.retire.retire(OTHER, 1)).isInstanceOf(NotEnoughIdleWorkersException.class);
    }

    // --- payroll ---------------------------------------------------------------------------------------

    @Test
    void eachCompleteDayIsPaidOnce() {
        staffed(); // Monday 09:00, 39 agency = 4,680 a day
        assertThat(h.pay.lastCompleteGameDay()).contains(MONDAY.minusDays(1));
        assertThat(h.pay.claimDue(null, MONDAY.minusDays(1), 25)).isEmpty(); // Monday is not over
        h.advance(Duration.ofHours(15)); // Tuesday 00:00
        LocalDate last = h.pay.lastCompleteGameDay().orElseThrow();
        assertThat(last).isEqualTo(MONDAY);
        assertThat(h.pay.claimDue(null, last, 25)).containsExactly(PLAYER);
        DayOutcome paid = h.pay.payNext(PLAYER, last);
        assertThat(paid.kind()).isEqualTo(DayOutcome.Kind.PAID);
        assertThat(paid.day()).isEqualTo(MONDAY);
        assertThat(paid.amount()).isEqualTo(39 * 120);
        assertThat(h.events.of(PayrollPaymentRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.requestId()).isEqualTo(StaffRequestIds.payroll(PLAYER, MONDAY));
            assertThat(e.amount()).isEqualTo(4_680);
        });
        assertThat(h.pay.payNext(PLAYER, last).kind()).isEqualTo(DayOutcome.Kind.NOTHING_DUE);
        assertThat(h.pay.claimDue(null, last, 25)).isEmpty();
        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, StaffRequestIds.payroll(PLAYER, MONDAY)))
                .isEqualTo(Outcome.applied(AnswerOutcome.PAYROLL_PAID));
        assertThat(h.payroll.days.values()).singleElement()
                .satisfies(d -> assertThat(d.status()).isEqualTo(PayrollDayStatus.PAID));
    }

    @Test
    void aRefusedDayIsCarriedIntoTheNext() {
        staffed();
        h.advance(Duration.ofHours(15));
        h.pay.payNext(PLAYER, MONDAY);
        assertThat(h.answer(PLAYER, WalletAnswer.DEBIT_REJECTED, StaffRequestIds.payroll(PLAYER, MONDAY)))
                .isEqualTo(Outcome.applied(AnswerOutcome.PAYROLL_CARRIED));
        assertThat(h.payroll.cursors.get(PLAYER).carriedUnpaid()).isEqualTo(4_680);
        h.advance(Duration.ofDays(1));
        DayOutcome tuesday = h.pay.payNext(PLAYER, MONDAY.plusDays(1));
        assertThat(tuesday.amount()).isEqualTo(2 * 4_680);
        assertThat(h.payroll.cursors.get(PLAYER).carriedUnpaid()).isZero();
    }

    @Test
    void aBusyCursorAndAZeroDay() {
        staffed();
        h.remove(PLAYER, AssetKind.AIRCRAFT, AIRCRAFT);
        h.remove(PLAYER, AssetKind.ROUTE, ROUTE);
        h.recordAsset.assetRemoved(new AssetFact(UUID.randomUUID(), PLAYER, AssetKind.HUB, HUB, 0));
        h.advance(Duration.ofHours(15));
        h.payroll.heldElsewhere.add(PLAYER);
        assertThat(h.pay.payNext(PLAYER, MONDAY).kind()).isEqualTo(DayOutcome.Kind.BUSY);
        h.payroll.heldElsewhere.clear();
        DayOutcome zero = h.pay.payNext(PLAYER, MONDAY);
        assertThat(zero.kind()).isEqualTo(DayOutcome.Kind.ZERO);
        assertThat(h.payroll.days).isEmpty();
        assertThat(h.events.of(PayrollPaymentRequested.class)).isEmpty();
    }

    @Test
    void theJobSkipsOldDaysAndCatchesUpOne() {
        staffed();
        h.advance(Duration.ofDays(4).plusHours(15)); // Saturday 00:00: Mon-Fri complete
        LocalDate last = h.pay.lastCompleteGameDay().orElseThrow();
        DayOutcome first = h.pay.payNext(PLAYER, last);
        assertThat(first.day()).isEqualTo(last.minusDays(1));
        assertThat(first.skipped()).isEqualTo(3);
        assertThat(h.pay.payNext(PLAYER, last).day()).isEqualTo(last);
        assertThat(h.pay.payNext(PLAYER, last).kind()).isEqualTo(DayOutcome.Kind.NOTHING_DUE);
    }

    @Test
    void beforeTheGameStartsNothingIsDue() {
        h.clocks.clock = null;
        assertThat(h.pay.lastCompleteGameDay()).isEmpty();
    }

    @Test
    void claimsAreBatchedByPlayerId() {
        staffed();
        h.open(OTHER, AssetKind.HUB, "LHR", 25);
        h.advance(Duration.ofHours(15));
        assertThat(h.pay.claimDue(null, MONDAY, 1)).containsExactly(PLAYER);
        assertThat(h.pay.claimDue(PLAYER, MONDAY, 1)).containsExactly(OTHER);
        assertThatThrownBy(() -> h.pay.claimDue(null, MONDAY, 26)).isInstanceOf(IllegalArgumentException.class);
    }
}
