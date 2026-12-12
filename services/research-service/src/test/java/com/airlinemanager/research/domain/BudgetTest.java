package com.airlinemanager.research.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.research.domain.model.BudgetStep;
import com.airlinemanager.research.domain.model.DailyBudget;
import com.airlinemanager.research.domain.model.ResearchCursor;
import com.airlinemanager.research.domain.model.ResearchRequestIds;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static com.airlinemanager.research.domain.Fixtures.NOW;
import static com.airlinemanager.research.domain.Fixtures.PLAYER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BudgetTest {

    static final LocalDate TODAY = LocalDate.parse("2066-03-10");
    static final DailyBudget BUDGET = new DailyBudget(200_000, 100_000);

    @Test
    void theDailyBudgetGrowsWithTheLabLevel() {
        assertThat(BUDGET.amount(0)).isEqualTo(200_000);
        assertThat(BUDGET.amount(1)).isEqualTo(300_000);
        assertThat(BUDGET.amount(4)).isEqualTo(600_000);
        assertThatThrownBy(() -> BUDGET.amount(5)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> BUDGET.amount(-1)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void aFreshCursorCreditsTodayFirst() {
        assertThat(ResearchCursor.fresh(PLAYER).nextStep(TODAY, 7)).isEqualTo(new BudgetStep.Credit(TODAY));
    }

    @Test
    void creditingMovesTheCursorAndAsksTheWalletOncePerDay() {
        ResearchCursor.Credited credited = ResearchCursor.fresh(PLAYER).credit(TODAY, 300_000, NOW);

        assertThat(credited.cursor().lastCreditedGameDay()).isEqualTo(TODAY);
        assertThat(credited.request().amount()).isEqualTo(300_000);
        assertThat(credited.request().gameDay()).isEqualTo(TODAY);
        assertThat(credited.request().requestId()).isEqualTo(ResearchRequestIds.budget(PLAYER, TODAY));
        assertThat(credited.cursor().nextStep(TODAY, 7)).isEqualTo(new BudgetStep.NothingDue());
        assertThatThrownBy(() -> credited.cursor().credit(TODAY, 300_000, NOW))
                .as("never the same day twice").isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void missedDaysAreCaughtUpOldestFirst() {
        ResearchCursor cursor = new ResearchCursor(PLAYER, TODAY.minusDays(3));
        assertThat(cursor.nextStep(TODAY, 7)).isEqualTo(new BudgetStep.Credit(TODAY.minusDays(2)));
    }

    @Test
    void atMostSevenDaysAreCaughtUp() {
        ResearchCursor cursor = new ResearchCursor(PLAYER, TODAY.minusDays(20));

        BudgetStep step = cursor.nextStep(TODAY, 7);
        assertThat(step).isEqualTo(new BudgetStep.Skip(TODAY.minusDays(19), TODAY.minusDays(7)));

        ResearchCursor afterSkip = cursor.skippedThrough(TODAY.minusDays(7));
        int credits = 0;
        ResearchCursor c = afterSkip;
        while (c.nextStep(TODAY, 7) instanceof BudgetStep.Credit credit) {
            c = c.credit(credit.day(), 200_000, NOW).cursor();
            credits++;
        }
        assertThat(credits).isEqualTo(7);
        assertThat(c.lastCreditedGameDay()).isEqualTo(TODAY);
    }

    @Test
    void exactlySevenDueDaysAreAllCredited() {
        assertThat(new ResearchCursor(PLAYER, TODAY.minusDays(7)).nextStep(TODAY, 7))
                .isEqualTo(new BudgetStep.Credit(TODAY.minusDays(6)));
    }
}
