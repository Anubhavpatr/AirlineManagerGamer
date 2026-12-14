package com.airlinemanager.progression.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.progression.domain.exception.InvalidTierException;
import com.airlinemanager.progression.domain.model.ResultDay;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StandingDay;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief, A: thresholds, tiers, the seven-day average and the structural profit of an event. */
class StarsAndAverageTest {

    static final LocalDate D = LocalDate.parse("2026-12-20");
    final StarRules rules = StarRules.defaults();

    @ParameterizedTest(name = "average {0} → {1} stars")
    @CsvSource({"-1,0", "0,0", "4999,0", "5000,1", "19999,1", "20000,2", "49999,2", "50000,3", "99999,3",
            "100000,4", "199999,4", "200000,5", "399999,5", "400000,6", "749999,6", "750000,7", "1249999,7",
            "1250000,8", "1999999,8", "2000000,9", "2999999,9", "3000000,10", "99000000,10"})
    void starsAtAndUnderEachThreshold(long average, int stars) {
        assertThat(rules.starsFor(average)).isEqualTo(stars);
    }

    @Test
    void theNextStarAndItsThreshold() {
        assertThat(rules.next(0)).contains(new StarRules.NextStar(1, 5_000));
        assertThat(rules.next(4)).contains(new StarRules.NextStar(5, 200_000));
        assertThat(rules.next(9)).contains(new StarRules.NextStar(10, 3_000_000));
        assertThat(rules.next(10)).isEmpty();
    }

    @Test
    void thresholdsMustBeTenStrictlyIncreasingPositiveValues() {
        assertThatThrownBy(() -> new StarRules(List.of(1L, 2L))).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new StarRules(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 9L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> new StarRules(List.of(0L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L)))
                .isInstanceOf(InvariantViolationException.class);
        assertThat(new StarRules(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L)).starsFor(5)).isEqualTo(5);
    }

    @ParameterizedTest(name = "{0} stars → {1}")
    @CsvSource({"0,NONE", "1,REGIONAL", "3,REGIONAL", "4,CONTINENTAL", "6,CONTINENTAL", "7,GLOBAL", "10,GLOBAL"})
    void tiers(int stars, Tier tier) {
        assertThat(Tier.of(stars)).isEqualTo(tier);
    }

    @Test
    void tierFilterValues() {
        assertThat(Tier.parse("global")).isEqualTo(Tier.GLOBAL);
        assertThat(Tier.parse(" REGIONAL ")).isEqualTo(Tier.REGIONAL);
        assertThatThrownBy(() -> Tier.parse("GOLD")).isInstanceOfSatisfying(InvalidTierException.class,
                e -> assertThat(e.code()).isEqualTo("progression.invalid_tier"));
        assertThatThrownBy(() -> Tier.parse(null)).isInstanceOf(InvalidTierException.class);
    }

    @Test
    void theAverageCountsMissingDaysAsZero() {
        List<StandingDay> days = List.of(day(0, 70_000), day(-2, 7_000), day(-7, 1_000_000));
        assertThat(SevenDays.averageEnding(days, D)).isEqualTo(11_000); // (70,000 + 7,000) / 7; D−7 is outside
        assertThat(SevenDays.averageEnding(days, D.plusDays(6))).isEqualTo(10_000); // only D in D..D+6
        assertThat(SevenDays.averageEnding(days, D.plusDays(7))).isZero();
    }

    @Test
    void aNegativeAverageRoundsTowardsMinusInfinity() {
        assertThat(SevenDays.averageEnding(List.of(day(0, -1)), D)).isEqualTo(-1);
        assertThat(SevenDays.averageEnding(List.of(day(0, -15), day(-1, 1)), D)).isEqualTo(-2);
        assertThat(SevenDays.averageEnding(List.of(day(0, 13)), D)).isEqualTo(1);
    }

    @Test
    void theWindowHasSevenDaysOldestFirst() {
        List<SevenDays.DayEntry> window = SevenDays.window(List.of(day(0, 5), day(-3, -2)), D);
        assertThat(window).hasSize(7);
        assertThat(window.get(0)).isEqualTo(new SevenDays.DayEntry(D.minusDays(6), 0, false));
        assertThat(window.get(3)).isEqualTo(new SevenDays.DayEntry(D.minusDays(3), -2, true));
        assertThat(window.get(6)).isEqualTo(new SevenDays.DayEntry(D, 5, true));
    }

    @Test
    void theStructuralProfitOfAnEvent() {
        assertThat(ResultDay.of(9_000L, 10_000L, null)).isEqualTo(new ResultDay(9_000, true));
        assertThat(ResultDay.of(null, 10_000L, null)).isEqualTo(new ResultDay(10_000, false));
        assertThat(ResultDay.of(null, -3_000L, 3_000L)).isEqualTo(new ResultDay(-3_000, false));
        assertThat(ResultDay.of(null, null, 4_200L)).isEqualTo(new ResultDay(-4_200, false));
        assertThat(ResultDay.of(-5_000L, -3_000L, 3_000L)).isEqualTo(new ResultDay(-5_000, true));
        assertThatThrownBy(() -> ResultDay.of(null, null, null)).isInstanceOf(InvariantViolationException.class);
    }

    static StandingDay day(int offset, long profit) {
        return new StandingDay(D.plusDays(offset), profit, true);
    }
}
