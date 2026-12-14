package com.airlinemanager.homeview.domain;

import com.airlinemanager.homeview.domain.model.HomeStanding;
import com.airlinemanager.homeview.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 9, ADR 0031: the Home standing block. */
class HomeStandingTest {

    static final LocalDate DAY = LocalDate.parse("2066-09-11");
    static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");
    final HomeStanding s = HomeStanding.empty(new PlayerId(UUID.randomUUID()));

    @Test
    void unknownUntilTheFirstEventAndUnrankedUntilTheFirstRankRecorded() {
        assertThat(s.isKnown()).isFalse();
        assertThat(s.starsChanged(DAY, 1, "REGIONAL", 5_000, T0)).isTrue();
        assertThat(s.isKnown()).isTrue();
        assertThat(s.position()).isEmpty();
        assertThat(s.players()).isEmpty();
        assertThat(s.positions()).isEmpty();
    }

    @Test
    void newerStarsWinAndOlderOnesAreStale() {
        s.starsChanged(DAY.plusDays(1), 2, "REGIONAL", 20_000, T0);
        assertThat(s.starsChanged(DAY, 5, "CONTINENTAL", 200_000, T0.plusSeconds(60))).isFalse();
        assertThat(s.starsChanged(DAY.plusDays(1), 1, "REGIONAL", 5_000, T0.minusSeconds(1))).isFalse();
        assertThat(s.starsChanged(DAY.plusDays(1), 0, "NONE", 100, T0)).isTrue();
        assertThat(s.stars()).isZero();
        assertThat(s.tier()).isEqualTo("NONE");
    }

    @Test
    void ranksFillPositionPlayersAndTheLastSevenPositions() {
        s.starsChanged(DAY.plusDays(20), 3, "REGIONAL", 50_000, T0);
        for (int i = 0; i < 9; i++) {
            assertThat(s.rankRecorded(DAY.plusDays(i), 10 - i, 40, 1, 0, "NONE", T0)).isTrue();
        }
        assertThat(s.position()).contains(2);
        assertThat(s.players()).contains(40);
        assertThat(s.rankGameDay()).contains(DAY.plusDays(8));
        assertThat(s.positions()).hasSize(7).first().satisfies(p -> assertThat(p.gameDay()).isEqualTo(DAY.plusDays(2)));
        assertThat(s.stars()).as("StarsChanged owns the stars").isEqualTo(3);
        assertThat(s.rankRecorded(DAY, 1, 40, 1, 0, "NONE", T0)).as("older than the positions kept").isFalse();
    }

    @Test
    void aRankBeforeAnyStarsChangedFillsTheStars() {
        assertThat(s.rankRecorded(DAY, 1, 2, 20_000, 2, "REGIONAL", T0)).isTrue();
        assertThat(s.isKnown()).isTrue();
        assertThat(s.stars()).isEqualTo(2);
        assertThat(s.gameDay()).contains(DAY);
        assertThat(s.starsEventAt()).isEmpty();
        s.starsChanged(DAY, 1, "REGIONAL", 5_000, T0.minusSeconds(3600));
        assertThat(s.stars()).as("the first StarsChanged always applies").isEqualTo(1);
    }

    @Test
    void anOlderRankFillsThePositionsButNotTheCurrentPosition() {
        s.rankRecorded(DAY.plusDays(1), 4, 10, 1, 0, "NONE", T0);
        assertThat(s.rankRecorded(DAY, 7, 9, 1, 0, "NONE", T0.plusSeconds(5))).isTrue();
        assertThat(s.position()).contains(4);
        assertThat(s.positions()).extracting(HomeStanding.RankPosition::position).containsExactly(7, 4);
    }
}
