package com.airlinemanager.staff.application;

import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase.Outcome;
import com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.TrainingPaymentRequested;
import com.airlinemanager.staff.domain.event.TrainingPointsChanged;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.InvalidAreaException;
import com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException;
import com.airlinemanager.staff.domain.exception.TrainingNotFoundException;
import com.airlinemanager.staff.domain.exception.TrainingPendingException;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.Characteristic;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffRequestIds;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.TrainingStatus;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round 12 brief T-c to T-e with in-memory fakes: a training paid, capped with a refund, rejected, timed out,
 * answered late; the points event published once per change; the lock order.
 */
class TrainingUseCasesTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final PlayerId OTHER = PlayerId.of("77777777-7777-7777-7777-777777777777");

    final StaffHarness h = new StaffHarness();

    /** A hub (25 jobs) and 10 recruits hired. */
    void tenRecruits(PlayerId player) {
        h.open(player, AssetKind.HUB, "HUB-" + player, 25);
        HiringRequest hiring = h.hire.hire(player, 10);
        h.answer(player, WalletAnswer.DEBITED, hiring.requestId());
        h.events.clear();
        h.workforces.locks.clear();
    }

    TrainingRequest trained(String area, String step, int workers) {
        TrainingRequest t = h.train.train(PLAYER, area, step, workers);
        h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId());
        return h.query.training(PLAYER, t.requestId());
    }

    @Test
    void aPaidTrainingMovesTheWorkersAndPublishesThePointsOnce() {
        tenRecruits(PLAYER);
        TrainingRequest t = h.train.train(PLAYER, "GROUND", "ENTRY", 10);
        assertThat(h.workforces.locks).containsExactly("row:" + PLAYER);
        assertThat(h.events.of(TrainingPaymentRequested.class)).singleElement().satisfies(e -> {
            assertThat(e.requestId()).isEqualTo(t.requestId());
            assertThat(e.amount()).isEqualTo(4_000);
        });
        assertThat(h.query.workforce(PLAYER).pendingTraining()).isPresent();

        Outcome outcome = h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId());
        assertThat(outcome.applied()).isEqualTo(AnswerOutcome.TRAINED);
        TrainingRequest after = h.query.training(PLAYER, t.requestId());
        assertThat(after.status()).isEqualTo(TrainingStatus.TRAINED);
        assertThat(after.trainedWorkers()).contains(10);
        WorkforceView view = h.query.workforce(PLAYER);
        assertThat(view.levels().entry(TrainingArea.GROUND)).isEqualTo(10);
        assertThat(view.levels().recruits()).isZero();
        assertThat(view.pendingTraining()).isEmpty();
        assertThat(view.dailyPayroll()).isEqualTo(15 * 120 + 10 * 70);
        assertThat(h.events.of(WorkforceChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.dailyPayroll()).isEqualTo(15 * 120 + 10 * 70));
        assertThat(h.events.of(TrainingPointsChanged.class)).isEmpty(); // 10 units: no full gauge yet

        // the redelivered answer changes nothing
        h.events.clear();
        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId()).applied()).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(h.events.published).isEmpty();
    }

    @Test
    void aFullGaugePublishesTrainingPointsChanged() {
        h.open(PLAYER, AssetKind.HUB, "HUB", 25);
        h.open(PLAYER, AssetKind.ROUTE, "ROUTE", 25);
        HiringRequest hiring = h.hire.hire(PLAYER, 40);
        h.answer(PLAYER, WalletAnswer.DEBITED, hiring.requestId());
        h.events.clear();
        trained("TECHNICAL", "ENTRY", 40);
        assertThat(h.events.of(TrainingPointsChanged.class)).singleElement().satisfies(e -> {
            assertThat(e.playerId()).isEqualTo(PLAYER);
            assertThat(e.points().of(Characteristic.SAFETY)).isEqualTo(10);
            assertThat(e.points().values()).hasSize(6);
        });
        // retiring one of them (idle: 40 permanent, 50 jobs → none idle; close the route first)
        h.remove(PLAYER, AssetKind.ROUTE, "ROUTE");
        h.events.clear();
        h.retire.retire(PLAYER, 1);
        assertThat(h.events.of(TrainingPointsChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.points().of(Characteristic.SAFETY)).isZero());
    }

    @Test
    void aTrainingIsCappedWithARefundWhenWorkersLeftMeanwhile() {
        tenRecruits(PLAYER);
        h.remove(PLAYER, AssetKind.HUB, "HUB-" + PLAYER); // all 10 idle now
        TrainingRequest t = h.train.train(PLAYER, "CABIN", "ENTRY", 10);
        h.retire.retire(PLAYER, 3);
        h.events.clear();
        h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId());
        TrainingRequest after = h.query.training(PLAYER, t.requestId());
        assertThat(after.trainedWorkers()).contains(7);
        assertThat(after.refunded()).isEqualTo(1_200);
        assertThat(h.events.of(StaffRefundRequested.class)).singleElement().satisfies(r -> {
            assertThat(r.amount()).isEqualTo(1_200);
            assertThat(r.refundRequestId()).isEqualTo(StaffRequestIds.refund(t.requestId()));
        });
        // the refund's credit is not an answer to anything
        assertThat(h.answer(PLAYER, WalletAnswer.CREDITED, StaffRequestIds.refund(t.requestId())).kind())
                .isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
    }

    @Test
    void aRejectedTrainingChangesNothing() {
        tenRecruits(PLAYER);
        TrainingRequest t = h.train.train(PLAYER, "GROUND", "ENTRY", 5);
        h.events.clear();
        assertThat(h.answer(PLAYER, WalletAnswer.DEBIT_REJECTED, t.requestId()).applied())
                .isEqualTo(AnswerOutcome.TRAINING_REJECTED);
        assertThat(h.query.training(PLAYER, t.requestId()).status()).isEqualTo(TrainingStatus.REJECTED);
        assertThat(h.query.workforce(PLAYER).levels().recruits()).isEqualTo(10);
        assertThat(h.events.published).isEmpty();
        // a new training may be asked again
        assertThat(h.train.train(PLAYER, "GROUND", "ENTRY", 5).status()).isEqualTo(TrainingStatus.PAYMENT_PENDING);
    }

    @Test
    void aTrainingTimesOutAndALateDebitIsRefundedOnce() {
        tenRecruits(PLAYER);
        TrainingRequest t = h.train.train(PLAYER, "GROUND", "ENTRY", 10);
        h.events.clear();
        assertThat(h.trainingTimeouts.timeOutTrainingBatch(25)).isEqualTo(new TimeOutTrainingsUseCase.Batch(0, 0));
        h.advance(StaffHarness.TIMEOUT);
        assertThat(h.trainingTimeouts.timeOutTrainingBatch(25)).isEqualTo(new TimeOutTrainingsUseCase.Batch(1, 1));
        assertThat(h.query.training(PLAYER, t.requestId()).status()).isEqualTo(TrainingStatus.TIMED_OUT);
        assertThat(h.trainingTimeouts.timeOutTrainingBatch(25)).isEqualTo(new TimeOutTrainingsUseCase.Batch(0, 0));

        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId()).applied())
                .isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        assertThat(h.events.of(StaffRefundRequested.class)).singleElement()
                .satisfies(r -> assertThat(r.amount()).isEqualTo(4_000));
        assertThat(h.answer(PLAYER, WalletAnswer.DEBITED, t.requestId()).applied()).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(h.events.of(StaffRefundRequested.class)).hasSize(1);
        assertThat(h.query.workforce(PLAYER).levels().recruits()).isEqualTo(10);
    }

    @Test
    void theTrainingTimeoutClaimSkipsBusyWorkforcesAndLeavesHiringsAlone() {
        tenRecruits(PLAYER);
        tenRecruits(OTHER);
        h.train.train(PLAYER, "GROUND", "ENTRY", 1);
        h.train.train(OTHER, "GROUND", "ENTRY", 1);
        HiringRequest hiring = h.hire.hire(PLAYER, 1);
        h.advance(StaffHarness.TIMEOUT.plus(Duration.ofSeconds(1)));
        h.workforces.heldElsewhere.add(OTHER);
        assertThat(h.trainingTimeouts.timeOutTrainingBatch(25)).isEqualTo(new TimeOutTrainingsUseCase.Batch(1, 1));
        assertThat(h.query.workforce(OTHER).pendingTraining()).isPresent();
        assertThat(h.query.hiring(PLAYER, hiring.requestId()).isPending()).isTrue();
        assertThatThrownBy(() -> h.trainingTimeouts.timeOutTrainingBatch(26))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusalsAtTheRequest() {
        tenRecruits(PLAYER);
        assertThatThrownBy(() -> h.train.train(PLAYER, "GROUND", "ENTRY", 11))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
        assertThatThrownBy(() -> h.train.train(PLAYER, "SPACE", "ENTRY", 1)).isInstanceOf(InvalidAreaException.class);
        h.train.train(PLAYER, "GROUND", "ENTRY", 1);
        assertThatThrownBy(() -> h.train.train(PLAYER, "CABIN", "ENTRY", 1))
                .isInstanceOf(TrainingPendingException.class);
        // a hiring may still be asked while the training waits
        assertThat(h.hire.hire(PLAYER, 1).isPending()).isTrue();
        // without a workforce: nothing to train, nothing saved
        assertThatThrownBy(() -> h.train.train(OTHER, "GROUND", "ENTRY", 1))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
        assertThat(h.workforces.rows).doesNotContainKey(OTHER);
    }

    @Test
    void anotherPlayersTrainingIsNotFound() {
        tenRecruits(PLAYER);
        tenRecruits(OTHER);
        TrainingRequest t = h.train.train(PLAYER, "GROUND", "ENTRY", 1);
        assertThatThrownBy(() -> h.query.training(OTHER, t.requestId())).isInstanceOf(TrainingNotFoundException.class);
        assertThatThrownBy(() -> h.query.training(PLAYER, UUID.randomUUID()))
                .isInstanceOf(TrainingNotFoundException.class);
        // an answer naming the wrong player is unknown
        assertThat(h.answer(OTHER, WalletAnswer.DEBITED, t.requestId()).kind()).isEqualTo(Outcome.Kind.UNKNOWN_REQUEST);
    }

    @Test
    void theE2eJourney() {
        tenRecruits(PLAYER);
        trained("GROUND", "ENTRY", 10);
        trained("GROUND", "PROFESSIONAL", 2);
        trained("GROUND", "MANAGER", 1);
        WorkforceView v = h.query.workforce(PLAYER);
        assertThat(v.levels().managers()).isEqualTo(1);
        assertThat(v.levels().entry(TrainingArea.GROUND)).isEqualTo(8);
        assertThat(v.levels().professional(TrainingArea.GROUND)).isEqualTo(1);
        assertThat(v.permanentWorkers()).isEqualTo(10);
        assertThatThrownBy(() -> h.train.train(PLAYER, "GROUND", "ENTRY", 11))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
    }
}
