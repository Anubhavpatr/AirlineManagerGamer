package com.airlinemanager.progression.application;

import com.airlinemanager.progression.application.port.in.PlayerNameFact;
import com.airlinemanager.progression.application.port.in.RankingView;
import com.airlinemanager.progression.domain.event.RankRecorded;
import com.airlinemanager.progression.domain.exception.InvalidPageException;
import com.airlinemanager.progression.domain.exception.InvalidTierException;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.Tier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static com.airlinemanager.progression.application.ProgressionHarness.MONDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Round 9 brief, A, with fakes: the ranking once per day, one day of catch-up, {@code RankRecorded} batches. */
class RankingUseCasesTest {

    final ProgressionHarness h = new ProgressionHarness();
    final PlayerId rich = ProgressionHarness.player();
    final PlayerId poor = ProgressionHarness.player();

    @BeforeEach
    void twoPlayersOnMonday() {
        h.startClock();
        h.settled(rich, MONDAY, null, 140_000L);
        h.settled(poor, MONDAY, null, 7_000L);
        h.replicateNames.playerName(new PlayerNameFact(UUID.randomUUID(), Instant.EPOCH, rich, "Rich Air"));
    }

    @Test
    void nothingIsBuiltBeforeTheClockStartsOrBeforeTheFirstMidnight() {
        h.clocks.clock = null;
        assertThat(h.build.clockStarted()).isFalse();
        assertThat(h.build.buildNext()).isEmpty();
        h.startClock();
        h.at(MONDAY);
        h.ranks.cursor = java.util.Optional.of(MONDAY.minusDays(1));
        assertThat(h.build.buildNext()).isEmpty();
    }

    @Test
    void theDayThatEndedIsBuiltOnceWithPreviousPositions() {
        h.at(MONDAY.plusDays(1));
        assertThat(h.build.buildNext()).hasValueSatisfying(b -> {
            assertThat(b.gameDay()).isEqualTo(MONDAY);
            assertThat(b.players()).isEqualTo(2);
            assertThat(b.skipped()).isZero();
        });
        assertThat(h.build.buildNext()).isEmpty();
        assertThat(h.ranks.snapshots.get(MONDAY)).extracting(e -> e.playerId()).containsExactly(rich, poor);
        assertThat(h.ranks.snapshots.get(MONDAY)).allSatisfy(e -> assertThat(e.previousPosition()).isNull());

        h.settled(poor, MONDAY.plusDays(1), null, 1_000_000L);
        h.at(MONDAY.plusDays(2));
        h.build.buildNext();
        assertThat(h.ranks.snapshots.get(MONDAY.plusDays(1))).extracting(e -> e.playerId(), e -> e.position(),
                e -> e.previousPosition()).containsExactly(
                org.assertj.core.groups.Tuple.tuple(poor, 1, 2), org.assertj.core.groups.Tuple.tuple(rich, 2, 1));
        assertThat(h.ranks.snapshotInserts).isEqualTo(2);
    }

    @Test
    void atMostOneDayIsCaughtUp() {
        h.ranks.cursor = java.util.Optional.of(MONDAY.minusDays(5));
        h.at(MONDAY.plusDays(2)); // Tuesday ended; Monday may be caught up; the days before are skipped
        assertThat(h.build.buildNext()).hasValueSatisfying(b -> {
            assertThat(b.gameDay()).isEqualTo(MONDAY);
            assertThat(b.skipped()).isEqualTo(4); // M−4..M−1
        });
        assertThat(h.build.buildNext()).hasValueSatisfying(b -> assertThat(b.gameDay()).isEqualTo(MONDAY.plusDays(1)));
        assertThat(h.build.buildNext()).isEmpty();
        assertThat(h.ranks.snapshots.keySet()).containsExactly(MONDAY, MONDAY.plusDays(1));
    }

    @Test
    void anExistingSnapshotOnlyMovesTheCursorAndAHeldCursorIsSkipped() {
        h.at(MONDAY.plusDays(1));
        h.ranks.cursorHeldElsewhere = true;
        assertThat(h.build.buildNext()).isEmpty();
        h.ranks.cursorHeldElsewhere = false;
        h.ranks.snapshots.put(MONDAY, java.util.List.of());
        assertThat(h.build.buildNext()).hasValueSatisfying(b -> assertThat(b.players()).isNull());
        assertThat(h.ranks.cursor).contains(MONDAY);
        assertThat(h.ranks.snapshotInserts).isZero();
    }

    @Test
    void playersWithoutADayInTheFourteenDaysAreNotRanked() {
        h.at(MONDAY.plusDays(15)); // Monday+14 ended: Monday is 14 days back, outside D−13..D
        h.ranks.cursor = java.util.Optional.of(MONDAY.plusDays(13));
        h.build.buildNext();
        assertThat(h.ranks.snapshots.get(MONDAY.plusDays(14))).isEmpty();
    }

    @Test
    void rankRecordedIsPublishedInBatchesOncePerEntry() {
        for (int i = 0; i < 30; i++) {
            h.settled(ProgressionHarness.player(), MONDAY, null, (long) i);
        }
        h.at(MONDAY.plusDays(1));
        h.build.buildNext();
        assertThat(h.publish.publishBatch(100)).isEqualTo(25);
        assertThat(h.publish.publishBatch(25)).isEqualTo(7);
        assertThat(h.publish.publishBatch(25)).isZero();
        assertThat(h.events.of(RankRecorded.class)).hasSize(32)
                .allSatisfy(e -> assertThat(e.players()).isEqualTo(32))
                .extracting(RankRecorded::position).doesNotHaveDuplicates();
        assertThat(h.events.of(RankRecorded.class).get(0)).satisfies(e -> {
            assertThat(e.playerId()).isEqualTo(rich);
            assertThat(e.position()).isEqualTo(1);
            assertThat(e.stars()).isEqualTo(2); // 140,000 / 7 = 20,000 → 2★
        });
    }

    @Test
    void thePageShowsNamesTheFilterAndMyOwnLine() {
        h.at(MONDAY.plusDays(1));
        h.build.buildNext();
        RankingView all = h.getRanking.ranking(poor, null, null);
        assertThat(all.gameDay()).isEqualTo(MONDAY);
        assertThat(all.players()).isEqualTo(2);
        assertThat(all.pageSize()).isEqualTo(50);
        assertThat(all.entries()).extracting(RankingView.Line::displayName).containsExactly("Rich Air", "Unknown airline");
        assertThat(all.me().position()).isEqualTo(2);

        RankingView none = h.getRanking.ranking(poor, "NONE", 0);
        assertThat(none.entries()).extracting(RankingView.Line::playerId).containsExactly(poor);
        assertThat(none.players()).isEqualTo(1);
        assertThat(none.me().tier()).isEqualTo(Tier.NONE);
        assertThat(h.getRanking.ranking(poor, "GLOBAL", 0).entries()).isEmpty();
        assertThat(h.getRanking.ranking(poor, null, 1).entries()).isEmpty();
        assertThat(h.getRanking.ranking(ProgressionHarness.player(), "", 0).me()).isNull();
        assertThatThrownBy(() -> h.getRanking.ranking(poor, "GOLD", 0)).isInstanceOf(InvalidTierException.class);
        assertThatThrownBy(() -> h.getRanking.ranking(poor, null, -1)).isInstanceOf(InvalidPageException.class);
    }

    @Test
    void beforeTheFirstSnapshotThePageIsEmpty() {
        RankingView view = h.getRanking.ranking(poor, null, 0);
        assertThat(view.gameDay()).isNull();
        assertThat(view.entries()).isEmpty();
        assertThat(view.me()).isNull();
    }
}
