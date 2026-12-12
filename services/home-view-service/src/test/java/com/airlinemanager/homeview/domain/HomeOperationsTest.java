package com.airlinemanager.homeview.domain;

import com.airlinemanager.domaincore.InvariantViolationException;
import com.airlinemanager.homeview.domain.model.HomeOperations;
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
        assertThat(o.settled(DAY, 30, 4, 26, T0.plusSeconds(3600))).isFalse();
        assertThat(o.profit()).isEqualTo(16);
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
