package com.airlinemanager.progression.application;

import com.airlinemanager.progression.application.port.in.DailyResultFact;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;
import com.airlinemanager.progression.application.service.AllocateCharacteristicPointsService;
import com.airlinemanager.progression.application.service.BuildRankingService;
import com.airlinemanager.progression.application.service.GetCharacteristicPointsService;
import com.airlinemanager.progression.application.service.GetRankingService;
import com.airlinemanager.progression.application.service.GetStandingService;
import com.airlinemanager.progression.application.service.GrantCharacteristicPointsService;
import com.airlinemanager.progression.application.service.PublishRanksService;
import com.airlinemanager.progression.application.service.RecordDailyResultService;
import com.airlinemanager.progression.application.service.ReplicatePlayerNameService;
import com.airlinemanager.progression.domain.model.GameClock;
import com.airlinemanager.progression.domain.model.PlayerId;
import com.airlinemanager.progression.domain.model.StarRules;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The progression use cases on in-memory fakes. Game time = real time from {@link #REAL_START} (speed 1). */
final class ProgressionHarness {

    static final Instant REAL_START = Instant.parse("2026-12-14T00:00:00Z");
    static final LocalDate MONDAY = LocalDate.parse("2026-12-14");

    final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(REAL_START.plus(Duration.ofHours(9)));
    final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    final InMemoryFakes.Events events = new InMemoryFakes.Events();
    final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks();
    final InMemoryFakes.Standings standings = new InMemoryFakes.Standings();
    final InMemoryFakes.Points points = new InMemoryFakes.Points();
    final InMemoryFakes.Names names = new InMemoryFakes.Names();
    final InMemoryFakes.Ranks ranks = new InMemoryFakes.Ranks();
    final StarRules rules = StarRules.defaults();

    final RecordDailyResultService record = new RecordDailyResultService(standings, inbox, events, rules, clock);
    final ReplicatePlayerNameService replicateNames = new ReplicatePlayerNameService(names, inbox);
    final GrantCharacteristicPointsService grant = new GrantCharacteristicPointsService(points, inbox, clock);
    final AllocateCharacteristicPointsService allocate = new AllocateCharacteristicPointsService(points, events, clock);
    final GetCharacteristicPointsService getPoints = new GetCharacteristicPointsService(points);
    final GetStandingService getStanding = new GetStandingService(standings, rules);
    final GetRankingService getRanking = new GetRankingService(ranks, names);
    final BuildRankingService build = new BuildRankingService(ranks, standings, clocks, rules, clock);
    final PublishRanksService publish = new PublishRanksService(ranks, events, clock);

    void startClock() {
        clocks.clock = new GameClock(REAL_START, REAL_START, 1, REAL_START);
    }

    /** Game time to {@code day} at 01:00. */
    void at(LocalDate day) {
        clock.now = REAL_START.plus(Duration.ofDays(day.toEpochDay() - MONDAY.toEpochDay())).plus(Duration.ofHours(1));
    }

    RecordDailyResultUseCase.Outcome settled(PlayerId player, LocalDate day, Long profit, Long structuralProfit) {
        return record.dailyResult(new DailyResultFact(UUID.randomUUID(), clock.instant(), player, day,
                structuralProfit, profit, null));
    }

    RecordDailyResultUseCase.Outcome unpaid(PlayerId player, LocalDate day, long amount, Long profit,
                                            Long structuralProfit) {
        return record.dailyResult(new DailyResultFact(UUID.randomUUID(), clock.instant(), player, day,
                structuralProfit, profit, amount));
    }

    static PlayerId player() {
        return new PlayerId(UUID.randomUUID());
    }
}
