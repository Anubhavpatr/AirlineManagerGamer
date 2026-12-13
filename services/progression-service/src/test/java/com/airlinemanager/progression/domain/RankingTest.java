package com.airlinemanager.progression.domain;

import com.airlinemanager.progression.domain.event.RankRecorded;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Ranking;
import com.airlinemanager.progression.domain.model.RankingCandidate;
import com.airlinemanager.progression.domain.model.RankingCursor;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Round 9 brief, A: ranking order, ties, dense positions and the cursor. */
class RankingTest {

    static final LocalDate D = LocalDate.parse("2026-12-20");
    static final PlayerId A = new PlayerId(UUID.fromString("00000000-0000-0000-0000-00000000000a"));
    static final PlayerId B = new PlayerId(UUID.fromString("00000000-0000-0000-0000-00000000000b"));
    static final PlayerId C = new PlayerId(UUID.fromString("00000000-0000-0000-0000-00000000000c"));
    static final PlayerId E = new PlayerId(UUID.fromString("00000000-0000-0000-0000-00000000000e"));

    @Test
    void highestAverageFirstWithDensePositions() {
        List<RankingEntry> entries = Ranking.rank(D, List.of(
                new RankingCandidate(A, 1_000, 0, D),
                new RankingCandidate(B, 250_000, 5, D),
                new RankingCandidate(C, -500, 0, D)), Map.of(B, 2, C, 1));
        assertThat(entries).extracting(RankingEntry::playerId).containsExactly(B, A, C);
        assertThat(entries).extracting(RankingEntry::position).containsExactly(1, 2, 3);
        assertThat(entries).extracting(RankingEntry::previousPosition).containsExactly(2, null, 1);
        assertThat(entries.get(0).tier()).isEqualTo(Tier.CONTINENTAL);
        assertThat(entries).allSatisfy(e -> assertThat(e.gameDay()).isEqualTo(D));
    }

    @Test
    void tiesGoToMoreStarsThenTheEarlierFirstDayThenThePlayerId() {
        List<RankingEntry> entries = Ranking.rank(D, List.of(
                new RankingCandidate(E, 5_000, 1, D.minusDays(1)),
                new RankingCandidate(C, 5_000, 1, D.minusDays(1)),
                new RankingCandidate(B, 5_000, 1, D.minusDays(9)),
                new RankingCandidate(A, 5_000, 2, D)), Map.of());
        assertThat(entries).extracting(RankingEntry::playerId).containsExactly(A, B, C, E);
        assertThat(entries).extracting(RankingEntry::position).containsExactly(1, 2, 3, 4);
    }

    @Test
    void anEmptyDayHasAnEmptySnapshot() {
        assertThat(Ranking.rank(D, List.of(), Map.of())).isEmpty();
    }

    @Test
    void rankRecordedCarriesTheSnapshotSize() {
        RankingEntry entry = new RankingEntry(D, A, 2, null, 7_000, 1, Tier.REGIONAL);
        RankRecorded e = entry.recorded(3, Instant.EPOCH);
        assertThat(e.position()).isEqualTo(2);
        assertThat(e.previousPosition()).isNull();
        assertThat(e.players()).isEqualTo(3);
        assertThat(e.tier()).isEqualTo(Tier.REGIONAL);
    }

    @Test
    void theCursorBuildsYesterdayAndCatchesUpAtMostOneDay() {
        LocalDate today = D.plusDays(1);
        assertThat(RankingCursor.nextDay(Optional.empty(), today)).contains(D);
        assertThat(RankingCursor.nextDay(Optional.of(D), today)).isEmpty();
        assertThat(RankingCursor.nextDay(Optional.of(D.plusDays(3)), today)).isEmpty();
        assertThat(RankingCursor.nextDay(Optional.of(D.minusDays(1)), today)).contains(D);
        assertThat(RankingCursor.nextDay(Optional.of(D.minusDays(2)), today)).contains(D.minusDays(1));
        assertThat(RankingCursor.nextDay(Optional.of(D.minusDays(10)), today)).contains(D.minusDays(1));
        assertThat(RankingCursor.skipped(Optional.of(D.minusDays(10)), D.minusDays(1))).isEqualTo(8);
        assertThat(RankingCursor.skipped(Optional.of(D.minusDays(1)), D)).isZero();
        assertThat(RankingCursor.skipped(Optional.empty(), D)).isZero();
    }
}
