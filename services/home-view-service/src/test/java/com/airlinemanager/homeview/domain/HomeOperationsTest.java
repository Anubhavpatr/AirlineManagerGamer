package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.HomeOperations;
import com.airlinemanager.homeview.domain.model.ResultDayEntry;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The daily result projection's rules (ADR 0023): latest game day wins, unpaid figures, invariants. */
class HomeOperationsTest {

    static final PlayerId PLAYER = new PlayerId(UUID.randomUUID());
    static final Instant T0 = Instant.parse("2026-12-12T04:00:00Z");
    static final LocalDate DAY = LocalDate.parse("2066-09-11");

    @Test
    void emptyHasNoDay() {
        HomeOperations o = HomeOperations.empty(PLAYER);
        assertThat(o.gameDay()).isEmpty();
        assertThat(o.eventAt()).isEmpty();
    }

    @Test
    void newerDayWinsWhateverTheRealTime() {
        HomeOperations o = HomeOperations.empty(PLAYER);
        assertThat(o.settled(DAY, 10, 4, 6, T0)).isTrue();
        assertThat(o.settled(DAY.plusDays(1), 20, 4, 16, T0.minusSeconds(3600))).isTrue();
        // Round 9: the older day no longer changes the block, but it still fills the seven-day strip.
        assertThat(o.settled(DAY, 30, 4, 26, T0.plusSeconds(3600))).isTrue();
        assertThat(o.profit()).isEqualTo(16);
        assertThat(o.gameDay()).contains(DAY.plusDays(1));
        assertThat(o.lastSevenDays()).extracting(ResultDayEntry::gameDay, ResultDayEntry::profit)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(DAY, 26L),
                        org.assertj.core.groups.Tuple.tuple(DAY.plusDays(1), 16L));
        assertThat(o.settled(DAY, 1, 1, 0, T0)).as("an earlier event of a stored day").isFalse();
    }

    @Test
    void theStripKeepsTheSevenDaysEndingAtTheNewestDay() {
        HomeOperations o = HomeOperations.empty(PLAYER);
        for (int i = 0; i < 10; i++) {
            o.settled(DAY.plusDays(i), 10, 4, i, 9_000L + i, T0.plusSeconds(i));
        }
        assertThat(o.lastSevenDays()).hasSize(7).first().satisfies(d -> {
            assertThat(d.gameDay()).isEqualTo(DAY.plusDays(3));
            assertThat(d.structuralProfit()).isEqualTo(9_003L);
        });
        assertThat(o.settled(DAY.plusDays(2), 10, 4, 6, T0.plusSeconds(99))).as("outside the strip").isFalse();
    }

    @Test
    void anUnpaidDayWithTheRound9FieldsShowsRevenueCostsAndProfit() {
        HomeOperations o = HomeOperations.empty(PLAYER);
        assertThat(o.unpaid(DAY, 4_200, -3_000L, 1_000L, 4_000L, -4_815L, T0)).isTrue();
        assertThat(o.revenue()).contains(1_000L);
        assertThat(o.costs()).contains(4_000L);
        assertThat(o.profit()).isEqualTo(-3_000);
        assertThat(o.isUnpaid()).isTrue();
        assertThat(o.lastSevenDays()).singleElement()
                .isEqualTo(new ResultDayEntry(DAY, -3_000, -4_815L, T0));
        o.unpaid(DAY.plusDays(1), 700, T0);
        assertThat(o.revenue()).isEmpty();
        assertThat(o.profit()).isEqualTo(-700);
        assertThat(o.lastSevenDays().get(1).structuralProfit()).isNull();
    }

    @Test
    void unpaidKnowsOnlyTheAmount() {
        HomeOperations o = HomeOperations.restore(PLAYER, DAY, 10L, 4L, 6, false, T0);
        assertThat(o.unpaid(DAY.plusDays(1), 0, T0)).isTrue();
        assertThat(o.profit()).isZero();
        assertThat(o.isUnpaid()).isTrue();
        assertThat(o.revenue()).isEmpty();
        assertThatThrownBy(() -> o.unpaid(DAY.plusDays(2), -1, T0)).isInstanceOf(InvariantViolationException.class);
    }

    @Test
    void invariants() {
        assertThatThrownBy(() -> HomeOperations.restore(PLAYER, null, null, null, 0, true, T0))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeOperations.restore(PLAYER, DAY, null, null, 0, true, null))
                .isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeOperations.empty(null)).isInstanceOf(InvariantViolationException.class);
        assertThatThrownBy(() -> HomeOperations.empty(PLAYER).settled(null, 1, 1, 0, T0))
                .isInstanceOf(InvariantViolationException.class);
    }
}
