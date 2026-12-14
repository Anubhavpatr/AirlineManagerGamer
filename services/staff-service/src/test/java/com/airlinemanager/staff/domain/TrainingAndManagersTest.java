package com.airlinemanager.staff.domain;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.staff.domain.event.StaffRefundRequested;
import com.airlinemanager.staff.domain.event.TrainingPaymentRequested;
import com.airlinemanager.staff.domain.event.TrainingPointsChanged;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.exception.InvalidAreaException;
import com.airlinemanager.staff.domain.exception.InvalidTrainingStepException;
import com.airlinemanager.staff.domain.exception.InvalidWorkersException;
import com.airlinemanager.staff.domain.exception.NotEnoughTrainableWorkersException;
import com.airlinemanager.staff.domain.exception.TrainingPendingException;
import com.airlinemanager.staff.domain.model.AnswerOutcome;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.Characteristic;
import com.airlinemanager.staff.domain.model.ManagerRules;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.StaffRequestIds;
import com.airlinemanager.staff.domain.model.TrainingArea;
import com.airlinemanager.staff.domain.model.TrainingAreas;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingGauges;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.TrainingStatus;
import com.airlinemanager.staff.domain.model.TrainingStep;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import com.airlinemanager.staff.domain.model.Workforce;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 12 brief T-a to T-e: levels, wages, retirement order, training, gauges and points, managers. */
class TrainingAndManagersTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");
    static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    static final Wages WAGES = Wages.defaults();
    static final TrainingCosts COSTS = TrainingCosts.defaults();
    static final Duration TIMEOUT = Duration.ofMinutes(2);

    static StaffLevels levels(int recruits, Map<TrainingArea, Integer> entry, Map<TrainingArea, Integer> pro,
                              int managers) {
        return new StaffLevels(recruits, entry, pro, managers);
    }

    /** {@code jobs} hub jobs and {@code levels}; payroll computed; no events. */
    static Workforce workforce(int jobs, StaffLevels levels) {
        int agency = Math.max(0, jobs - levels.permanent());
        return Workforce.restore(PLAYER, jobs, 0, 0, levels, WAGES, WAGES.dailyPayroll(agency, levels), List.of(),
                List.of());
    }

    static <T> List<T> events(List<DomainEvent> all, Class<T> type) {
        return all.stream().filter(type::isInstance).map(type::cast).toList();
    }

    static UUID trainPaid(Workforce w, String area, String step, int workers) {
        UUID id = UUID.randomUUID();
        w.requestTraining(area, step, workers, id, COSTS, NOW);
        w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW);
        return id;
    }

    // --- T-a: wages per level and the payroll ------------------------------------------------------------

    @Test
    void theRoundTenPayrollIsUnchangedForRecruits() {
        assertThat(WAGES.dailyPayroll(27, 10)).isEqualTo(27 * 120 + 10 * 60);
        assertThat(WAGES.dailyPayroll(27, StaffLevels.recruitsOnly(10))).isEqualTo(3_840);
    }

    @Test
    void eachLevelHasItsWage() {
        StaffLevels l = levels(1, Map.of(TrainingArea.GROUND, 1, TrainingArea.CABIN, 1),
                Map.of(TrainingArea.TECHNICAL, 1), 0);
        assertThat(WAGES.dailyPayroll(2, l)).isEqualTo(2 * 120 + 60 + 2 * 70 + 85);
    }

    @Test
    void withAManagerEachCoveredWorkerSavesSix() {
        // 10 permanent: 7 entry, 2 professionals, 1 manager: covered 9, saving 54 (the e2e numbers)
        StaffLevels l = levels(0, Map.of(TrainingArea.GROUND, 7), Map.of(TrainingArea.GROUND, 2), 1);
        assertThat(ManagerRules.covered(l)).isEqualTo(9);
        assertThat(ManagerRules.savingPerDay(l)).isEqualTo(54);
        assertThat(ManagerRules.overRatio(l)).isFalse();
        assertThat(WAGES.dailyPayroll(0, l)).isEqualTo(7 * 70 + 2 * 85 + 160 - 54);
    }

    @Test
    void atTheRatioEdgeNoSurchargeAndOnePastItEveryManagerCostsFortyMore() {
        StaffLevels atRatio = levels(40, Map.of(), Map.of(), 1); // 40 non-managers, 1 manager
        assertThat(ManagerRules.covered(atRatio)).isEqualTo(40);
        assertThat(ManagerRules.overRatio(atRatio)).isFalse();
        assertThat(WAGES.dailyPayroll(0, atRatio)).isEqualTo(40 * 60 + 160 - 240);

        StaffLevels past = levels(41, Map.of(), Map.of(), 1);
        assertThat(ManagerRules.covered(past)).isEqualTo(40);
        assertThat(ManagerRules.overRatio(past)).isTrue();
        assertThat(ManagerRules.surchargePerDay(past)).isEqualTo(40);
        assertThat(WAGES.dailyPayroll(0, past)).isEqualTo(41 * 60 + 200 - 240);

        StaffLevels twoPast = levels(81, Map.of(), Map.of(), 2);
        assertThat(ManagerRules.surchargePerDay(twoPast)).isEqualTo(80);
        assertThat(WAGES.dailyPayroll(0, twoPast)).isEqualTo(81 * 60 + 2 * 200 - 80 * 6);
    }

    @Test
    void withoutManagersNeitherSavingNorSurcharge() {
        StaffLevels l = StaffLevels.recruitsOnly(100);
        assertThat(ManagerRules.covered(l)).isZero();
        assertThat(ManagerRules.overRatio(l)).isFalse();
        assertThat(ManagerRules.surchargePerDay(l)).isZero();
    }

    @Test
    void thePayrollIsNeverBelowZero() {
        Wages cheap = new Wages(1, 1, 1, 1, 1, 1);
        StaffLevels l = levels(40, Map.of(), Map.of(), 1); // 40 + 1 gross, saving 240
        assertThat(cheap.dailyPayroll(0, l)).isZero();
    }

    @Test
    void wagesWithDifferentLevelPayAreNotTheSamePay() {
        assertThat(WAGES.samePayAs(new Wages(120, 60, 300, 70, 85, 160))).isTrue();
        assertThat(WAGES.samePayAs(new Wages(120, 60, 300, 71, 85, 160))).isFalse();
        assertThat(WAGES.samePayAs(new Wages(120, 60, 300, 70, 85, 161))).isFalse();
    }

    // --- T-a: retirement order ---------------------------------------------------------------------------

    @Test
    void retirementTakesRecruitsThenEntryThenProfessionalsInAreaOrderManagersLast() {
        StaffLevels l = levels(2, Map.of(TrainingArea.CABIN, 2, TrainingArea.GROUND, 1),
                Map.of(TrainingArea.TECHNICAL, 1, TrainingArea.COMMERCIAL, 1), 1);
        StaffLevels r = l.retire(4); // 2 recruits, 1 GROUND entry, 1 CABIN entry
        assertThat(r.recruits()).isZero();
        assertThat(r.entry(TrainingArea.GROUND)).isZero();
        assertThat(r.entry(TrainingArea.CABIN)).isEqualTo(1);
        r = r.retire(2); // the last CABIN entry, then COMMERCIAL before TECHNICAL
        assertThat(r.totalEntry()).isZero();
        assertThat(r.professional(TrainingArea.COMMERCIAL)).isZero();
        assertThat(r.professional(TrainingArea.TECHNICAL)).isEqualTo(1);
        assertThat(r.managers()).isEqualTo(1);
        r = r.retire(1);
        assertThat(r.managers()).isEqualTo(1);
        assertThat(r.retire(1).permanent()).isZero();
    }

    @Test
    void retiringTrainedStaffLowersThePointsAndPublishesThem() {
        Workforce w = workforce(0, levels(0, Map.of(TrainingArea.GROUND, 40), Map.of(), 0));
        assertThat(w.trainingPoints().of(Characteristic.RELIABILITY)).isEqualTo(10);
        w.retire(1, WAGES, NOW);
        List<DomainEvent> all = w.pullDomainEvents();
        assertThat(events(all, TrainingPointsChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.points().of(Characteristic.RELIABILITY)).isZero());
        assertThat(events(all, WorkforceChanged.class)).hasSize(1);
    }

    @Test
    void retiringRecruitsPublishesNoPoints() {
        Workforce w = workforce(0, levels(5, Map.of(TrainingArea.GROUND, 40), Map.of(), 0));
        w.retire(5, WAGES, NOW);
        assertThat(events(w.pullDomainEvents(), TrainingPointsChanged.class)).isEmpty();
    }

    // --- T-b, T-d: areas, gauges and points ---------------------------------------------------------------

    @Test
    void eachAreaFeedsItsThreeCharacteristics() {
        assertThat(TrainingAreas.all()).extracting(TrainingAreas.Definition::area)
                .containsExactly(TrainingArea.GROUND, TrainingArea.CABIN, TrainingArea.COMMERCIAL, TrainingArea.TECHNICAL);
        assertThat(TrainingAreas.characteristics(TrainingArea.GROUND)).containsExactly(Characteristic.RELIABILITY,
                Characteristic.SAFETY, Characteristic.VALUE_FOR_MONEY);
        assertThat(TrainingAreas.characteristics(TrainingArea.CABIN)).containsExactly(Characteristic.COMFORT,
                Characteristic.ONBOARD_EXPERIENCE, Characteristic.SAFETY);
        assertThat(TrainingAreas.characteristics(TrainingArea.COMMERCIAL)).containsExactly(Characteristic.EXTRAS,
                Characteristic.VALUE_FOR_MONEY, Characteristic.COMFORT);
        assertThat(TrainingAreas.characteristics(TrainingArea.TECHNICAL)).containsExactly(Characteristic.SAFETY,
                Characteristic.RELIABILITY, Characteristic.ONBOARD_EXPERIENCE);
    }

    @ParameterizedTest(name = "e={0} p={1}: A {2}u {3}p, B {4}u {5}p, C {6}u {7}p")
    @CsvSource({
            "39, 0,   39, 0,  0, 0,  0, 0",
            "40, 0,   40, 10, 0, 0,  0, 0",
            "0, 39,   39, 0,  39, 0, 19, 0",
            "0, 40,   40, 10, 40, 10, 20, 0",
            "0, 79,   79, 10, 79, 10, 39, 0",
            "0, 80,   80, 20, 80, 20, 40, 10",
            "10, 0,   10, 0,  0, 0,  0, 0"})
    void gaugesFillAndTurnIntoPointsEveryFortyUnits(int e, int p, int aUnits, int aPoints, int bUnits, int bPoints,
                                                     int cUnits, int cPoints) {
        StaffLevels l = levels(0, Map.of(TrainingArea.GROUND, e), Map.of(TrainingArea.GROUND, p), 0);
        List<TrainingGauges.Gauge> g = TrainingGauges.gauges(TrainingArea.GROUND, l);
        assertThat(g).extracting(TrainingGauges.Gauge::characteristic).containsExactly(Characteristic.RELIABILITY,
                Characteristic.SAFETY, Characteristic.VALUE_FOR_MONEY);
        assertThat(g).extracting(TrainingGauges.Gauge::size).containsOnly(40);
        assertThat(g).extracting(TrainingGauges.Gauge::units).containsExactly(aUnits, bUnits, cUnits);
        assertThat(g).extracting(TrainingGauges.Gauge::points).containsExactly(aPoints, bPoints, cPoints);
    }

    @Test
    void pointsAreSummedOverTheAreasAndCappedAtOneHundredFifty() {
        // SAFETY: GROUND B (p), CABIN C (p/2), TECHNICAL A (e + p)
        StaffLevels l = levels(0, Map.of(TrainingArea.TECHNICAL, 400),
                Map.of(TrainingArea.GROUND, 80, TrainingArea.CABIN, 80, TrainingArea.TECHNICAL, 200), 50);
        var points = TrainingGauges.points(l);
        assertThat(points.of(Characteristic.SAFETY)).isEqualTo(150); // 20 + 10 + 150 capped
        assertThat(points.of(Characteristic.RELIABILITY)).isEqualTo(70); // GROUND A 20 + TECHNICAL B 50
        assertThat(points.of(Characteristic.EXTRAS)).isZero();
        StaffLevels below = levels(0, Map.of(TrainingArea.TECHNICAL, 559), Map.of(), 0);
        assertThat(TrainingGauges.points(below).of(Characteristic.SAFETY)).isEqualTo(130);
        StaffLevels edge = levels(0, Map.of(TrainingArea.TECHNICAL, 600), Map.of(), 0);
        assertThat(TrainingGauges.points(edge).of(Characteristic.SAFETY)).isEqualTo(150);
        StaffLevels over = levels(0, Map.of(TrainingArea.TECHNICAL, 640), Map.of(), 0);
        assertThat(TrainingGauges.points(over).of(Characteristic.SAFETY)).isEqualTo(150);
    }

    @Test
    void managersGiveNoPoints() {
        assertThat(TrainingGauges.points(levels(0, Map.of(), Map.of(), 500))).isEqualTo(
                TrainingGauges.points(StaffLevels.none()));
    }

    // --- T-c: training --------------------------------------------------------------------------------------

    @Test
    void aTrainingRequestRecordsItsDebit() {
        Workforce w = workforce(37, StaffLevels.recruitsOnly(10));
        UUID id = UUID.randomUUID();
        TrainingRequest t = w.requestTraining("GROUND", "ENTRY", 10, id, COSTS, NOW);
        assertThat(t.status()).isEqualTo(TrainingStatus.PAYMENT_PENDING);
        assertThat(t.cost()).isEqualTo(4_000);
        assertThat(t.trainedWorkers()).isEmpty();
        assertThat(events(w.pullDomainEvents(), TrainingPaymentRequested.class)).singleElement()
                .satisfies(e -> {
                    assertThat(e.requestId()).isEqualTo(id);
                    assertThat(e.amount()).isEqualTo(4_000);
                    assertThat(e.area()).isEqualTo(TrainingArea.GROUND);
                    assertThat(e.step()).isEqualTo(TrainingStep.ENTRY);
                });
        assertThat(w.levels().recruits()).isEqualTo(10); // nothing moves before the payment
    }

    @Test
    void eachStepHasItsCost() {
        assertThat(COSTS.cost(TrainingStep.ENTRY, 3)).isEqualTo(1_200);
        assertThat(COSTS.cost(TrainingStep.PROFESSIONAL, 3)).isEqualTo(2_700);
        assertThat(COSTS.cost(TrainingStep.MANAGER, 3)).isEqualTo(7_500);
    }

    @Test
    void theRequestIsCheckedAreaStepWorkersPendingThenEligibility() {
        Workforce w = workforce(37, StaffLevels.recruitsOnly(10));
        assertThatThrownBy(() -> w.requestTraining("MOON", "X", 0, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidAreaException.class);
        assertThatThrownBy(() -> w.requestTraining(null, "ENTRY", 1, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidAreaException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "CAPTAIN", 0, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidTrainingStepException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", 0, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", null, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", 1_001, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(InvalidWorkersException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", 11, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
        w.requestTraining("GROUND", "ENTRY", 1, UUID.randomUUID(), COSTS, NOW);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", 1, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(TrainingPendingException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "ENTRY", 1_000, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(TrainingPendingException.class);
    }

    @Test
    void eachStepNeedsItsEligibleWorkers() {
        Workforce w = workforce(0, levels(3, Map.of(TrainingArea.GROUND, 2), Map.of(TrainingArea.CABIN, 1), 0));
        assertThat(w.levels().eligible(TrainingStep.ENTRY, TrainingArea.TECHNICAL)).isEqualTo(3);
        assertThat(w.levels().eligible(TrainingStep.PROFESSIONAL, TrainingArea.GROUND)).isEqualTo(2);
        assertThat(w.levels().eligible(TrainingStep.PROFESSIONAL, TrainingArea.CABIN)).isZero();
        assertThat(w.levels().eligible(TrainingStep.MANAGER, TrainingArea.CABIN)).isEqualTo(1);
        assertThatThrownBy(() -> w.requestTraining("CABIN", "PROFESSIONAL", 1, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
        assertThatThrownBy(() -> w.requestTraining("GROUND", "MANAGER", 1, UUID.randomUUID(), COSTS, NOW))
                .isInstanceOf(NotEnoughTrainableWorkersException.class);
    }

    @Test
    void theE2eJourneyEntryProfessionalThenAManager() {
        Workforce w = workforce(37, StaffLevels.recruitsOnly(10));
        trainPaid(w, "GROUND", "ENTRY", 10);
        assertThat(w.levels().entry(TrainingArea.GROUND)).isEqualTo(10);
        assertThat(TrainingGauges.gauges(TrainingArea.GROUND, w.levels()).get(0).units()).isEqualTo(10);
        trainPaid(w, "GROUND", "PROFESSIONAL", 2);
        trainPaid(w, "GROUND", "MANAGER", 1);
        assertThat(w.levels().managers()).isEqualTo(1);
        assertThat(ManagerRules.covered(w.levels())).isEqualTo(9);
        assertThat(ManagerRules.savingPerDay(w.levels())).isEqualTo(54);
        assertThat(w.permanent()).isEqualTo(10);
        assertThat(w.agency()).isEqualTo(27);
        assertThat(w.dailyPayroll()).isEqualTo(27 * 120 + 8 * 70 + 85 + 160 - 54);
    }

    @Test
    void aPaidTrainingIsAppliedAtOnceAndPublishesThePayrollAndPointsOnlyOnAChange() {
        Workforce w = workforce(0, levels(80, Map.of(TrainingArea.GROUND, 39), Map.of(), 0));
        w.pullDomainEvents();
        trainPaid(w, "GROUND", "ENTRY", 1); // gauge A reaches 40: 10 RELIABILITY points
        List<DomainEvent> all = w.pullDomainEvents();
        assertThat(events(all, WorkforceChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.dailyPayroll()).isEqualTo(79 * 60 + 40 * 70));
        assertThat(events(all, TrainingPointsChanged.class)).singleElement().satisfies(e -> {
            assertThat(e.points().of(Characteristic.RELIABILITY)).isEqualTo(10);
            assertThat(e.points().values()).hasSize(6);
            assertThat(e.changedAt()).isEqualTo(NOW);
        });
        trainPaid(w, "GROUND", "ENTRY", 1); // 41 units: still 10 points
        all = w.pullDomainEvents();
        assertThat(events(all, TrainingPointsChanged.class)).isEmpty();
        assertThat(events(all, WorkforceChanged.class)).hasSize(1); // the payroll changed
    }

    @Test
    void aPaidTrainingIsCappedAtTheWorkersStillEligibleWithTheExcessRefundedOnce() {
        Workforce w = workforce(0, StaffLevels.recruitsOnly(10));
        UUID id = UUID.randomUUID();
        w.requestTraining("CABIN", "ENTRY", 10, id, COSTS, NOW);
        w.retire(4, WAGES, NOW); // 6 recruits left
        w.pullDomainEvents();
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.TRAINED);
        TrainingRequest t = w.training(id).orElseThrow();
        assertThat(t.status()).isEqualTo(TrainingStatus.TRAINED);
        assertThat(t.trainedWorkers()).contains(6);
        assertThat(t.refunded()).isEqualTo(4 * 400);
        assertThat(w.levels().entry(TrainingArea.CABIN)).isEqualTo(6);
        assertThat(events(w.pullDomainEvents(), StaffRefundRequested.class)).singleElement().satisfies(r -> {
            assertThat(r.amount()).isEqualTo(1_600);
            assertThat(r.refundRequestId()).isEqualTo(StaffRequestIds.refund(id));
            assertThat(r.hiringRequestId()).isEqualTo(id);
        });
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.pullDomainEvents()).isEmpty();
    }

    @Test
    void aRejectedTrainingChangesNothing() {
        Workforce w = workforce(0, StaffLevels.recruitsOnly(10));
        UUID id = UUID.randomUUID();
        w.requestTraining("GROUND", "ENTRY", 10, id, COSTS, NOW);
        w.pullDomainEvents();
        assertThat(w.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, WAGES, NOW))
                .isEqualTo(AnswerOutcome.TRAINING_REJECTED);
        assertThat(w.training(id).orElseThrow().status()).isEqualTo(TrainingStatus.REJECTED);
        assertThat(w.levels().recruits()).isEqualTo(10);
        assertThat(w.pullDomainEvents()).isEmpty();
        assertThat(w.applyAnswer(WalletAnswer.DEBIT_REJECTED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.pendingTraining()).isEmpty();
    }

    @Test
    void aTimedOutTrainingIsRefundedOnceWhenTheDebitArrivesLate() {
        Workforce w = workforce(0, StaffLevels.recruitsOnly(10));
        UUID id = UUID.randomUUID();
        w.requestTraining("GROUND", "ENTRY", 10, id, COSTS, NOW);
        w.pullDomainEvents();
        assertThat(w.timeOutTraining(NOW.plus(TIMEOUT).minusSeconds(1), TIMEOUT)).isFalse();
        assertThat(w.timeOutTraining(NOW.plus(TIMEOUT), TIMEOUT)).isTrue();
        assertThat(w.timeOutTraining(NOW.plus(TIMEOUT), TIMEOUT)).isFalse(); // the re-check
        assertThat(w.training(id).orElseThrow().status()).isEqualTo(TrainingStatus.TIMED_OUT);
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.REFUND_REQUESTED);
        assertThat(events(w.pullDomainEvents(), StaffRefundRequested.class)).singleElement()
                .satisfies(r -> assertThat(r.amount()).isEqualTo(4_000));
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, id, WAGES, NOW)).isEqualTo(AnswerOutcome.NO_CHANGE);
        assertThat(w.levels().recruits()).isEqualTo(10);
    }

    @Test
    void aPendingHiringAndAPendingTrainingCoexist() {
        Workforce w = workforce(0, StaffLevels.recruitsOnly(10));
        w.assetAdded(AssetKind.HUB, 25, WAGES, NOW);
        UUID hiring = UUID.randomUUID();
        UUID training = UUID.randomUUID();
        w.requestHiring(5, hiring, WAGES, NOW);
        w.requestTraining("GROUND", "ENTRY", 10, training, COSTS, NOW);
        assertThat(w.pendingHiring()).isPresent();
        assertThat(w.pendingTraining()).isPresent();
        assertThat(w.ownsRequest(hiring)).isTrue();
        assertThat(w.ownsRequest(training)).isTrue();
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, training, WAGES, NOW)).isEqualTo(AnswerOutcome.TRAINED);
        assertThat(w.applyAnswer(WalletAnswer.DEBITED, hiring, WAGES, NOW)).isEqualTo(AnswerOutcome.HIRED);
        assertThat(w.levels().recruits()).isEqualTo(5);
        assertThat(w.levels().entry(TrainingArea.GROUND)).isEqualTo(10);
    }
}
