package com.airlinemanager.staff.domain;

import com.airlinemanager.staff.domain.model.ManagerRules;
import com.airlinemanager.staff.domain.model.ResearchPerks;
import com.airlinemanager.staff.domain.model.StaffLevels;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.Wages;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 13 brief U-e (ADR 0045): floored discounts, the manager cover 40 + bonus, totals that only grow. */
class ResearchPerksTest {

    static final Wages WAGES = Wages.defaults();

    static Wages wagesWithHiringCost(long hiringCost) {
        return new Wages(WAGES.agencyPerDay(), WAGES.permanentPerDay(), hiringCost, WAGES.entryPerDay(),
                WAGES.professionalPerDay(), WAGES.managerPerDay());
    }

    @Test
    void theDiscountIsFlooredAndNothingElseChanges() {
        Wages w = new ResearchPerks(20, 0, 0).applyTo(WAGES);
        assertThat(w.hiringCost()).isEqualTo(240);
        assertThat(w.permanentPerDay()).isEqualTo(WAGES.permanentPerDay());
        assertThat(w.coverPerManager()).isEqualTo(40);
        // 333 × 10 % = 33.3: the discount is 33, the cost 300
        assertThat(new ResearchPerks(10, 0, 0).applyTo(wagesWithHiringCost(333)).hiringCost()).isEqualTo(300);
        assertThat(new ResearchPerks(99, 0, 0).applyTo(wagesWithHiringCost(1)).hiringCost()).as("never free")
                .isEqualTo(1);
        assertThat(new ResearchPerks(0, 25, 0).applyTo(TrainingCosts.defaults()))
                .isEqualTo(new TrainingCosts(300, 675, 1_875));
        assertThat(new ResearchPerks(0, 10, 0).applyTo(new TrainingCosts(9, 19, 101)))
                .isEqualTo(new TrainingCosts(9, 18, 91));
        assertThat(ResearchPerks.NONE.applyTo(WAGES)).isEqualTo(WAGES);
        assertThat(ResearchPerks.NONE.applyTo(TrainingCosts.defaults())).isEqualTo(TrainingCosts.defaults());
    }

    @Test
    void theBonusMovesTheRatioEdge() {
        Wages w = new ResearchPerks(0, 0, 10).applyTo(WAGES);
        assertThat(w.coverPerManager()).isEqualTo(50);

        StaffLevels atEdge = new StaffLevels(50, Map.of(), Map.of(), 1); // 50 others, 1 manager
        assertThat(ManagerRules.covered(atEdge, 50)).isEqualTo(50);
        assertThat(ManagerRules.overRatio(atEdge, 50)).isFalse();
        assertThat(ManagerRules.overRatio(atEdge)).as("without the bonus").isTrue();
        assertThat(w.dailyPayroll(0, atEdge)).isEqualTo(50 * 60 + 160 - 50 * 6);
        assertThat(WAGES.dailyPayroll(0, atEdge)).isEqualTo(50 * 60 + 160 - 40 * 6 + 40);

        StaffLevels past = new StaffLevels(51, Map.of(), Map.of(), 1);
        assertThat(ManagerRules.covered(past, 50)).isEqualTo(50);
        assertThat(ManagerRules.overRatio(past, 50)).isTrue();
        assertThat(w.dailyPayroll(0, past)).isEqualTo(51 * 60 + 160 - 50 * 6 + 40);
    }

    @Test
    void mergingKeepsTheLargerTotalOfEachKindInAnyOrder() {
        ResearchPerks a = new ResearchPerks(20, 0, 5);
        ResearchPerks b = new ResearchPerks(10, 25, 0);
        assertThat(a.merge(b)).isEqualTo(b.merge(a)).isEqualTo(new ResearchPerks(20, 25, 5));
        assertThat(a.merge(a)).isEqualTo(a);
    }

    @Test
    void valuesAreKeptInTheirRange() {
        assertThat(ResearchPerks.clamped(-5, 250, 5_000)).isEqualTo(new ResearchPerks(0, 99, 1_000));
        assertThatThrownBy(() -> new ResearchPerks(100, 0, 0))
                .hasFieldOrPropertyWithValue("code", ResearchPerks.INVALID);
        assertThatThrownBy(() -> new ResearchPerks(0, 0, -1))
                .hasFieldOrPropertyWithValue("code", ResearchPerks.INVALID);
    }
}
