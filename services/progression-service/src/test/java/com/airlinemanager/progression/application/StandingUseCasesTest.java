package com.airlinemanager.progression.application;

import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase.Outcome;
import com.airlinemanager.progression.application.port.in.StandingView;
import com.airlinemanager.progression.domain.event.StarsChanged;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.airlinemanager.progression.application.ProgressionHarness.MONDAY;
import static org.assertj.core.api.Assertions.assertThat;

/** Round 9 brief, A, with fakes: a week of results → stars and {@code StarsChanged}; unpaid days; the API view. */
class StandingUseCasesTest {

    final ProgressionHarness h = new ProgressionHarness();
    final PlayerId player = ProgressionHarness.player();

    @Test
    void aWeekOfResultsEarnsStarsAndPublishesEachChange() {
        long[] profits = {35_000, 35_000, 35_000, 35_000, 0, 0, 0};
        for (int i = 0; i < 7; i++) {
            assertThat(h.settled(player, MONDAY.plusDays(i), null, profits[i])).isEqualTo(Outcome.RECORDED);
        }
        // averages: 5,000 (1★) 10,000 15,000 20,000 (2★) 20,000 20,000 20,000
        assertThat(h.events.of(StarsChanged.class)).extracting(StarsChanged::stars, StarsChanged::previousStars)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(1, null), org.assertj.core.groups.Tuple.tuple(2, 1));
        assertThat(h.standings.locks).startsWith("row:" + player, "advisory:" + player, "row:" + player);
        StandingView view = h.getStanding.standing(player);
        assertThat(view.stars()).isEqualTo(2);
        assertThat(view.tier()).isEqualTo(Tier.REGIONAL);
        assertThat(view.sevenDayAverage()).isEqualTo(20_000);
        assertThat(view.gameDay()).isEqualTo(MONDAY.plusDays(6));
        assertThat(view.days()).hasSize(7).first().isEqualTo(new SevenDays.DayEntry(MONDAY, 35_000, true));
        assertThat(view.next()).isEqualTo(new StarRules.NextStar(3, 50_000));

        h.settled(player, MONDAY.plusDays(7), null, 0L); // Monday's 35,000 leaves the window: 15,000 → 1★
        assertThat(h.events.of(StarsChanged.class)).last().satisfies(e -> {
            assertThat(e.stars()).isEqualTo(1);
            assertThat(e.previousStars()).isEqualTo(2);
            assertThat(e.sevenDayAverage()).isEqualTo(15_000);
        });
    }

    @Test
    void unpaidDaysWithAndWithoutTheRound9Fields() {
        h.unpaid(player, MONDAY, 4_200, null, null); // round 7/8: −amount
        h.unpaid(player, MONDAY.plusDays(1), 3_000, -3_000L, null); // profit
        h.unpaid(player, MONDAY.plusDays(2), 3_000, -3_000L, -4_815L); // structuralProfit
        assertThat(h.getStanding.standing(player).days()).extracting(SevenDays.DayEntry::structuralProfit)
                .endsWith(-4_200L, -3_000L, -4_815L);
        assertThat(h.standings.rows.get(player).days()).extracting(d -> d.structural())
                .containsExactly(false, false, true);
    }

    @Test
    void aRound9EventReplacesTheDerivedValueOfTheSameDay() {
        h.settled(player, MONDAY, 10_000L, null);
        assertThat(h.settled(player, MONDAY, 10_000L, 8_185L)).isEqualTo(Outcome.REPLACED);
        assertThat(h.settled(player, MONDAY, 10_000L, 1L)).isEqualTo(Outcome.DUPLICATE_DAY);
        assertThat(h.standings.rows.get(player).days()).singleElement()
                .satisfies(d -> assertThat(d.structuralProfit()).isEqualTo(8_185));
    }

    @Test
    void aRedeliveredEventIsADuplicate() {
        DailyResultFact fact = new DailyResultFact(UUID.randomUUID(), h.clock.instant(), player, MONDAY, 1L, 1L, null);
        assertThat(h.record.dailyResult(fact)).isEqualTo(Outcome.RECORDED);
        assertThat(h.record.dailyResult(fact)).isEqualTo(Outcome.DUPLICATE_EVENT);
        assertThat(h.events.of(StarsChanged.class)).hasSize(1);
    }

    @Test
    void beforeTheFirstResultTheStandingIsEmpty() {
        StandingView view = h.getStanding.standing(player);
        assertThat(view.stars()).isZero();
        assertThat(view.tier()).isEqualTo(Tier.NONE);
        assertThat(view.sevenDayAverage()).isZero();
        assertThat(view.gameDay()).isNull();
        assertThat(view.days()).isEmpty();
        assertThat(view.next()).isEqualTo(new StarRules.NextStar(1, 5_000));
    }

    @Test
    void tenStarsHaveNoNext() {
        h.settled(player, MONDAY, null, 21_000_000L);
        StandingView view = h.getStanding.standing(player);
        assertThat(view.stars()).isEqualTo(10);
        assertThat(view.tier()).isEqualTo(Tier.GLOBAL);
        assertThat(view.next()).isNull();
    }
}
