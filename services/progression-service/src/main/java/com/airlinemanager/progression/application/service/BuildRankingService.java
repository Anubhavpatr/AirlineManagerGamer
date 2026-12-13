package com.airlinemanager.progression.application.service;

import com.airlinemanager.progression.application.port.in.BuildRankingUseCase;
import com.airlinemanager.progression.application.port.out.GameClockRepository;
import com.airlinemanager.progression.application.port.out.RankingStore;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.domain.model.Ranking;
import com.airlinemanager.progression.domain.model.RankingCandidate;
import com.airlinemanager.progression.domain.model.RankingCursor;
import com.airlinemanager.progression.domain.model.RankingEntry;
import com.airlinemanager.progression.domain.model.SevenDays;
import com.airlinemanager.progression.domain.model.StarRules;
import com.airlinemanager.progression.domain.model.Standing;
import com.airlinemanager.progression.domain.model.GameClock;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * One ranking snapshot per mini transaction (round 9 brief, A). Lock order: the cursor row
 * ({@code FOR UPDATE SKIP LOCKED}: a second replica skips), then the snapshot insert (primary key
 * {@code game_day}: the backstop). Standings are read without locks (committed days); a day recorded
 * after the build is not in that snapshot.
 */
public class BuildRankingService implements BuildRankingUseCase {

    private final RankingStore ranking;
    private final StandingRepository standings;
    private final GameClockRepository clocks;
    private final StarRules rules;
    private final Clock clock;

    public BuildRankingService(RankingStore ranking, StandingRepository standings, GameClockRepository clocks,
                               StarRules rules, Clock clock) {
        this.ranking = ranking;
        this.standings = standings;
        this.clocks = clocks;
        this.rules = rules;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean clockStarted() {
        return clocks.current().isStarted();
    }

    @Override
    @Transactional
    public Optional<Built> buildNext() {
        GameClock gameClock = clocks.current();
        if (!gameClock.isStarted()) {
            return Optional.empty();
        }
        Optional<RankingStore.CursorClaim> claim = ranking.claimCursor();
        if (claim.isEmpty()) {
            return Optional.empty();
        }
        Optional<LocalDate> last = claim.get().lastBuilt();
        Optional<LocalDate> next = RankingCursor.nextDay(last, gameClock.gameDayAt(clock.instant()));
        if (next.isEmpty()) {
            return Optional.empty();
        }
        LocalDate day = next.get();
        long skipped = RankingCursor.skipped(last, day);
        Integer players = null;
        if (!ranking.snapshotExists(day)) {
            List<RankingCandidate> candidates = standings.withDayBetween(day.minusDays(Standing.WINDOW_DAYS - 1), day)
                    .stream().map(s -> candidate(s, day)).toList();
            List<RankingEntry> entries = Ranking.rank(day, candidates, ranking.positions(day.minusDays(1)));
            ranking.saveSnapshot(day, entries, clock.instant());
            players = entries.size();
        }
        ranking.advanceCursor(day, clock.instant());
        return Optional.of(new Built(day, players, skipped));
    }

    private RankingCandidate candidate(Standing s, LocalDate day) {
        long average = SevenDays.averageEnding(s.days(), day);
        return new RankingCandidate(s.playerId(), average, rules.starsFor(average), s.firstDay().orElse(day));
    }
}
