package com.airlinemanager.staff.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.staff.domain.event.HiringPaymentRequested;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.HiringPendingException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughAgencyWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughIdleWorkersException;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.HiringStatus;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffRequestIds;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import com.airlinemanager.staff.domain.model.Workforce;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkforceTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    static final Wages WAGES = Wages.defaults();
    static final Duration TIMEOUT = Duration.ofMinutes(2);

    /** A hub (25 jobs) and one route (6 jobs): 31 jobs, all agency. */
    static Workforce withHubAndRoute() {
        Workforce w = Workforce.start(PLAYER, WAGES);
        w.assetAdded(AssetKind.HUB, 25, WAGES, NOW);
        w.assetAdded(AssetKind.ROUTE, 6, WAGES, NOW);
        w.pullDomainEvents();
        return w;
    }

    static <T> List<T> events(Workforce w, Class<T> type) {
        return w.pullDomainEvents().stream().filter(type::isInstance).map(type::cast).toList();
    }

    static Workforce hired(int workers) {
        Workforce w = withHubAndRoute();
        UUID id = UUID.randomUUID();
        w.requestHiring(workers, id, WAGES, NOW);
        w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW);
        w.pullDomainEvents();
        return w;
    }

    // --- jobs, agency, idle, payroll ------------------------------------------------------------------------

    @Test
    void assetsBringJobsFilledByAgencyWorkers() {
        Workforce w = Workforce.start(PLAYER, WAGES);
        w.assetAdded(AssetKind.HUB, 25, WAGES, NOW);
        WorkforceChanged changed = events(w, WorkforceChanged.class).getFirst();
        assertThat(changed.jobs()).isEqualTo(25);
        assertThat(changed.agencyWorkers()).isEqualTo(25);
        assertThat(changed.permanentWorkers()).isZero();
        assertThat(changed.idleWorkers()).isZero();
        assertThat(changed.dailyPayroll()).isEqualTo(25 * 120);
        assertThat(changed.changedAt()).isEqualTo(NOW);
        w.assetAdded(AssetKind.AIRCRAFT, 6, WAGES, NOW);
        assertThat(w.jobs()).isEqualTo(31);
        assertThat(w.aircraftJobs()).isEqualTo(6);
    }

    @Test
    void agencyAndIdleBelowEqualAndAbovePermanent() {
        Workforce below = hired(10); // 31 jobs, 10 permanent
        assertThat(below.agency()).isEqualTo(21);
        assertThat(below.idle()).isZero();
        assertThat(below.dailyPayroll()).isEqualTo(21 * 120 + 10 * 60);

        Workforce equal = hired(31);
        assertThat(equal.agency()).isZero();
        assertThat(equal.idle()).isZero();
        assertThat(equal.dailyPayroll()).isEqualTo(31 * 60);

        Workforce above = hired(31);
        above.assetRemoved(AssetKind.ROUTE, 6, WAGES, NOW); // 25 jobs, 31 permanent
        assertThat(above.agency()).isZero();
        assertThat(above.idle()).isEqualTo(6);
        assertThat(above.dailyPayroll()).isEqualTo(31 * 60); // idle staff are still paid
        WorkforceChanged changed = events(above, WorkforceChanged.class).getFirst();
        assertThat(changed.idleWorkers()).isEqualTo(6);
        assertThat(changed.jobs()).isEqualTo(25);
    }

    @Test
    void aZeroJobAssetRecordsNoChange() {
        Workforce w = withHubAndRoute();
        w.assetAdded(AssetKind.AIRCRAFT, 0, WAGES, NOW);
        assertThat(w.pullDomainEvents()).isEmpty();
    }

    @Test
    void newWagesApplyAtTheNextChange() {
        Workforce w = withHubAndRoute();
        Wages raised = new Wages(200, 60, 300);
        w.assetAdded(AssetKind.AIRCRAFT, 0, raised, NOW); // jobs unchanged, pay changed
        assertThat(events(w, WorkforceChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.dailyPayroll()).isEqualTo(31 * 200));
        assertThat(w.wages()).isEqualTo(raised);
    }

    @Test
    void jobsNeverGoNegative() {
        Workforce w = withHubAndRoute();
        w.assetRemoved(AssetKind.ROUTE, 99, WAGES, NOW);
        assertThat(w.routeJobs()).isZero();
        assertThat(w.jobs()).isEqualTo(25);
    }

    // --- hiring ---------------------------------------------------------------------------------------------

    @Test
    void hiringRequestsTheDebitAndWaitsForTheWallet() {
        Workforce w = withHubAndRoute();
        UUID id = UUID.randomUUID();
        HiringRequest hiring = w.requestHiring(10, id, WAGES, NOW);
        assertThat(hiring.status()).isEqualTo(HiringStatus.PAYMENT_PENDING);
        assertThat(hiring.cost()).isEqualTo(3_000);
        assertThat(w.pendingHiring()).contains(hiring);
        assertThat(events(w, HiringPaymentRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.requestId()).isEqualTo(id);
            assertThat(e.workers()).isEqualTo(10);
            assertThat(e.amount()).isEqualTo(3_000);
        });
        assertThat(w.permanent()).isZero(); // nothing changes before the debit
    }

    @Test
    void hiringBounds() {
        Workforce w = withHubAndRoute(); // 31 agency
        assertThatThrownBy(() -> w.requestHiring(0, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestHiring(null, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestHiring(-3, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestHiring(32, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(NotEnoughAgencyWorkersException.class);
        assertThatThrownBy(() -> Workforce.start(PLAYER, WAGES).requestHiring(1, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(NotEnoughAgencyWorkersException.class);
        w.requestHiring(31, UUID.randomUUID(), WAGES, NOW); // exactly the agency workers
    }

    @Test
    void onlyOneHiringAtATime() {
        Workforce w = withHubAndRoute();
        w.requestHiring(5, UUID.randomUUID(), WAGES, NOW);
        assertThatThrownBy(() -> w.requestHiring(5, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(HiringPendingException.class);
        assertThatThrownBy(() -> w.requestHiring(0, UUID.randomUUID(), WAGES, NOW))
                .as("invalid is checked first").isInstanceOf(InvalidWorkersException.class);
    }

    @Test
    void aDebitHiresTheWorkersAndLowersThePayroll() {
        Workforce w = withHubAndRoute();
        UUID id = UUID.randomUUID();
        w.requestHiring(10, id, WAGES, NOW);
        w.pullDomainEvents();
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.HIRED);
        assertThat(w.permanent()).isEqualTo(10);
        assertThat(w.hiring(id).orElseThrow().status()).isEqualTo(HiringStatus.HIRED);
        assertThat(w.hiring(id).orElseThrow().hired()).isEqualTo(10);
        assertThat(events(w, WorkforceChanged.class)).singleElement().satisfies(e -> {
            assertThat(e.permanentWorkers()).isEqualTo(10);
            assertThat(e.agencyWorkers()).isEqualTo(21);
            assertThat(e.dailyPayroll()).isEqualTo(21 * 120 + 10 * 60);
        });
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.permanent()).isEqualTo(10);
    }

    @Test
    void aHiringIsCappedAtTheJobsAndTheExcessRefunded() {
        Workforce w = withHubAndRoute(); // 31 agency
        UUID id = UUID.randomUUID();
        w.requestHiring(10, id, WAGES, NOW);
        w.assetRemoved(AssetKind.HUB, 25, WAGES, NOW); // 6 agency left
        w.pullDomainEvents();
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.HIRED);
        assertThat(w.permanent()).isEqualTo(6);
        HiringRequest hiring = w.hiring(id).orElseThrow();
        assertThat(hiring.hired()).isEqualTo(6);
        assertThat(hiring.refunded()).isEqualTo(4 * 300);
        assertThat(hiring.refundRequestId()).contains(StaffRequestIds.refund(id));
        List<DomainEvent> all = w.pullDomainEvents();
        assertThat(all).filteredOn(StaffRefundRequested.class::isInstance).singleElement()
                .isInstanceOfSatisfying(StaffRefundRequested.class, e -> {
                    assertThat(e.amount()).isEqualTo(1_200);
                    assertThat(e.refundRequestId()).isEqualTo(StaffRequestIds.refund(id));
                    assertThat(e.hiringRequestId()).isEqualTo(id);
                });
    }

    @Test
    void aRejectedDebitHiresNobody() {
        Workforce w = withHubAndRoute();
        UUID id = UUID.randomUUID();
        w.requestHiring(10, id, WAGES, NOW);
        w.pullDomainEvents();
        assertThat(w.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, WAGES, NOW))
                .isEqualTo(AnswerOutcome.HIRING_REJECTED);
        assertThat(w.permanent()).isZero();
        assertThat(w.pendingHiring()).isEmpty();
        assertThat(w.pullDomainEvents()).isEmpty();
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        w.requestHiring(10, UUID.randomUUID(), WAGES, NOW); // free again
    }

    @Test
    void aTimedOutHiringRefundsALateDebitOnce() {
        Workforce w = withHubAndRoute();
        UUID id = UUID.randomUUID();
        w.requestHiring(10, id, WAGES, NOW);
        w.pullDomainEvents();
        assertThat(w.isHiringOverdue(NOW.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(w.timeOutHiring(NOW.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(w.timeOutHiring(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(w.hiring(id).orElseThrow().status()).isEqualTo(HiringStatus.TIMED_OUT);
        assertThat(w.timeOutHiring(NOW.plus(TIMEOUT), TIMEOUT)).isFalse();
        assertThat(w.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        assertThat(events(w, StaffRefundRequested.class)).singleElement()
                .satisfies(e -> assertThat(e.amount()).isEqualTo(3_000));
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.permanent()).isZero();
        assertThat(w.applyAnswer(WalletAnswer.CREDITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
    }

    @Test
    void aForeignRequestIsAnInvariantViolation() {
        Workforce w = withHubAndRoute();
        assertThatThrownBy(() -> w.applyAnswer(WalletAnswer.DEBITED, UUID.randomUUID(), WAGES, NOW))
                .isInstanceOf(InvariantViolationException.class);
    }

    // --- retirement -----------------------------------------------------------------------------------------

    @Test
    void retirementOfIdleStaffOnly() {
        Workforce w = hired(31);
        w.assetRemoved(AssetKind.ROUTE, 6, WAGES, NOW); // 6 idle
        w.pullDomainEvents();
        assertThatThrownBy(() -> w.retire(0, WAGES, NOW)).isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.retire(null, WAGES, NOW)).isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.retire(7, WAGES, NOW)).isInstanceOf(NotEnoughIdleWorkersException.class);
        w.retire(6, WAGES, NOW); // exactly the idle staff
        assertThat(w.permanent()).isEqualTo(25);
        assertThat(w.idle()).isZero();
        assertThat(events(w, WorkforceChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.dailyPayroll()).isEqualTo(25 * 60));
        assertThatThrownBy(() -> w.retire(1, WAGES, NOW)).isInstanceOf(NotEnoughIdleWorkersException.class);
        assertThatThrownBy(() -> hired(10).retire(1, WAGES, NOW)).isInstanceOf(NotEnoughIdleWorkersException.class);
    }
}
