package com.airlinemanager.staff.application;

import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.ResearchPerksFact;
import com.airlinemanager.staff.application.port.in.WorkforceView;
import com.airlinemanager.staff.domain.event.WorkforceChanged;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.HiringRequest;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.TrainingRequest;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.WalletAnswer;
import com.airlinemanager.staff.domain.model.Workforce;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Round 13 brief U-e with in-memory fakes: the perks are stored in one mini transaction and applied to the workforce
 * in a second one, {@code WorkforceChanged} is published once, and a pending request keeps its cost.
 */
class ResearchPerksUseCasesTest {

    static final PlayerId PLAYER = PlayerId.of("66666666-6666-6666-6666-666666666666");

    final StaffHarness h = new StaffHarness();

    RecordResearchPerksUseCase.Outcome researched(UUID eventId, int hiring, int training, int cover) {
        return h.recordPerks.researchCompleted(new ResearchPerksFact(eventId, PLAYER,
                new ResearchPerks(hiring, training, cover), h.clock.instant()));
    }

    /** 50 jobs, 50 recruits and 1 manager: past the ratio of 40, at the ratio of 50. */
    void fiftyRecruitsAndAManager() {
        StaffLevels levels = new StaffLevels(50, Map.of(), Map.of(), 1);
        Wages wages = StaffHarness.WAGES;
        h.workforces.rows.put(PLAYER, Workforce.restore(PLAYER, 50, 0, 0, levels, wages,
                wages.dailyPayroll(0, levels), List.of(), List.of()));
    }

    @Test
    void theCoverBonusIsStoredThenAppliedAndWorkforceChangedIsPublishedOnce() {
        fiftyRecruitsAndAManager();
        UUID event = UUID.randomUUID();

        assertThat(researched(event, 0, 0, 10)).isEqualTo(RecordResearchPerksUseCase.Outcome.APPLIED);
        assertThat(h.workforces.locks).as("the first transaction leaves the workforce alone").isEmpty();
        assertThat(h.events.published).isEmpty();

        assertThat(h.applyPerks.recompute(PLAYER)).isEqualTo(ApplyResearchPerksUseCase.Outcome.PAYROLL_CHANGED);
        assertThat(h.workforces.locks).containsExactly("row:" + PLAYER);
        assertThat(h.perks.locks).as("the perks are read, not locked").isEmpty();
        assertThat(h.events.published).hasSize(1);
        assertThat(h.events.of(WorkforceChanged.class)).singleElement()
                .satisfies(e -> assertThat(e.dailyPayroll()).isEqualTo(50 * 60 + 160 - 50 * 6));

        // The redelivered event stores nothing, and its second step publishes nothing.
        assertThat(researched(event, 0, 0, 10)).isEqualTo(RecordResearchPerksUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.applyPerks.recompute(PLAYER)).isEqualTo(ApplyResearchPerksUseCase.Outcome.NO_CHANGE);
        assertThat(h.events.published).hasSize(1);
    }

    @Test
    void aCrashBetweenTheStepsIsRepairedByTheRedelivery() {
        fiftyRecruitsAndAManager();
        UUID event = UUID.randomUUID();
        researched(event, 0, 0, 10); // crash here: the workforce is not recomputed

        assertThat(researched(event, 0, 0, 10)).isEqualTo(RecordResearchPerksUseCase.Outcome.DUPLICATE_EVENT);
        assertThat(h.applyPerks.recompute(PLAYER)).isEqualTo(ApplyResearchPerksUseCase.Outcome.PAYROLL_CHANGED);
        assertThat(h.events.of(WorkforceChanged.class)).hasSize(1);
    }

    @Test
    void discountsChangeNewRequestsAndAPendingOneKeepsItsCost() {
        h.open(PLAYER, AssetKind.HUB, "HUB", 25);
        HiringRequest before = h.hire.hire(PLAYER, 10);
        h.events.clear();
        researched(UUID.randomUUID(), 20, 25, 0);
        assertThat(h.applyPerks.recompute(PLAYER)).as("a discount does not change the payroll")
                .isEqualTo(ApplyResearchPerksUseCase.Outcome.NO_CHANGE);
        assertThat(h.events.published).isEmpty();
        assertThat(before.cost()).isEqualTo(3_000);
        assertThat(h.query.hiring(PLAYER, before.requestId()).cost()).isEqualTo(3_000);
        h.answer(PLAYER, WalletAnswer.DEBITED, before.requestId());

        assertThat(h.hire.hire(PLAYER, 10).cost()).isEqualTo(2_400);
        TrainingRequest training = h.train.train(PLAYER, "GROUND", "ENTRY", 10);
        assertThat(training.cost()).isEqualTo(3_000);

        WorkforceView view = h.query.workforce(PLAYER);
        assertThat(view.perks()).isEqualTo(new ResearchPerks(20, 25, 0));
        assertThat(view.wages().hiringCost()).isEqualTo(240);
        assertThat(view.trainingCosts()).isEqualTo(new TrainingCosts(300, 675, 1_875));
    }

    @Test
    void theLargerTotalWinsWhateverTheOrder() {
        assertThat(researched(UUID.randomUUID(), 20, 0, 0)).isEqualTo(RecordResearchPerksUseCase.Outcome.APPLIED);
        assertThat(researched(UUID.randomUUID(), 10, 0, 0)).isEqualTo(RecordResearchPerksUseCase.Outcome.NO_CHANGE);
        assertThat(researched(UUID.randomUUID(), 0, 25, 0)).isEqualTo(RecordResearchPerksUseCase.Outcome.APPLIED);
        assertThat(h.perks.perksOf(PLAYER)).isEqualTo(new ResearchPerks(20, 25, 0));
    }

    @Test
    void perksBeforeTheFirstAssetWaitForTheWorkforce() {
        researched(UUID.randomUUID(), 20, 0, 10);
        assertThat(h.applyPerks.recompute(PLAYER)).isEqualTo(ApplyResearchPerksUseCase.Outcome.NO_WORKFORCE);
        assertThat(h.events.published).isEmpty();
        assertThat(h.query.workforce(PLAYER).wages().hiringCost()).isEqualTo(240);

        h.open(PLAYER, AssetKind.HUB, "HUB", 25);
        assertThat(h.hire.hire(PLAYER, 10).cost()).isEqualTo(2_400);
        assertThat(h.query.workforce(PLAYER).wages().coverPerManager()).isEqualTo(50);
    }
}
