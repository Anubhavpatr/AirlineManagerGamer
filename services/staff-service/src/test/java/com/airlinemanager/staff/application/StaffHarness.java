package com.airlinemanager.staff.application;

import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.application.port.in.WalletAnswerCommand;
import com.airlinemanager.staff.application.service.CacheGameClockService;
import com.airlinemanager.staff.application.service.GetWorkforceService;
import com.airlinemanager.staff.application.service.HandleWalletAnswerService;
import com.airlinemanager.staff.application.service.HireStaffService;
import com.airlinemanager.staff.application.service.HiringTimeoutService;
import com.airlinemanager.staff.application.service.PayrollService;
import com.airlinemanager.staff.application.service.RecordAssetService;
import com.airlinemanager.staff.application.service.RetireStaffService;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.GameClock;
import com.airlinemanager.staff.domain.model.PlayerId;
import com.airlinemanager.staff.domain.model.Wages;
import com.airlinemanager.staff.domain.model.WalletAnswer;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** The staff use cases wired to in-memory fakes; game time = real time from Monday 00:00 (speed 1). */
final class StaffHarness {

    static final Instant REAL_START = Instant.parse("2031-01-06T00:00:00Z"); // a Monday
    static final Duration TIMEOUT = Duration.ofMinutes(2);
    static final Wages WAGES = Wages.defaults();

    final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(REAL_START.plus(Duration.ofHours(9)));
    final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    final InMemoryFakes.Events events = new InMemoryFakes.Events();
    final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks();
    final InMemoryFakes.Workforces workforces = new InMemoryFakes.Workforces();
    final InMemoryFakes.Assets assets = new InMemoryFakes.Assets();
    final InMemoryFakes.Payroll payroll = new InMemoryFakes.Payroll();

    final InMemoryFakes.Perks perks = new InMemoryFakes.Perks();
    final com.airlinemanager.staff.application.service.PlayerTerms terms =
            new com.airlinemanager.staff.application.service.PlayerTerms(WAGES,
                    com.airlinemanager.staff.domain.model.TrainingCosts.defaults(), perks);

    final RecordAssetService recordAsset = new RecordAssetService(workforces, assets, payroll, inbox, events, clocks,
            terms, clock);
    final HireStaffService hire = new HireStaffService(workforces, events, terms, clock);
    final RetireStaffService retire = new RetireStaffService(workforces, events, terms, clock);
    final GetWorkforceService query = new GetWorkforceService(workforces, terms);
    final HandleWalletAnswerService answers = new HandleWalletAnswerService(workforces, payroll, inbox, events, terms,
            clock);
    final HiringTimeoutService timeouts = new HiringTimeoutService(workforces, events, clock, TIMEOUT);
    final PayrollService pay = new PayrollService(payroll, workforces, events, clocks, clock);
    final CacheGameClockService cacheClock = new CacheGameClockService(clocks, inbox);
    final com.airlinemanager.staff.application.service.TrainStaffService train =
            new com.airlinemanager.staff.application.service.TrainStaffService(workforces, events, terms, clock);
    final com.airlinemanager.staff.application.service.RecordResearchPerksService recordPerks =
            new com.airlinemanager.staff.application.service.RecordResearchPerksService(perks, inbox);
    final com.airlinemanager.staff.application.service.ApplyResearchPerksService applyPerks =
            new com.airlinemanager.staff.application.service.ApplyResearchPerksService(workforces, events, terms, clock);
    final com.airlinemanager.staff.application.service.TrainingTimeoutService trainingTimeouts =
            new com.airlinemanager.staff.application.service.TrainingTimeoutService(workforces, events, clock,
                    TIMEOUT);

    StaffHarness() {
        clocks.clock = new GameClock(REAL_START, REAL_START, 1, REAL_START);
    }

    RecordAssetUseCase.Outcome open(PlayerId player, AssetKind kind, String assetId, int jobs) {
        return recordAsset.assetOpened(new AssetFact(UUID.randomUUID(), player, kind, assetId, jobs));
    }

    RecordAssetUseCase.Outcome remove(PlayerId player, AssetKind kind, String assetId) {
        return recordAsset.assetRemoved(new AssetFact(UUID.randomUUID(), player, kind, assetId, 0));
    }

    HandleWalletAnswerUseCase.Outcome answer(PlayerId player, WalletAnswer kind, UUID requestId) {
        return answers.handle(new WalletAnswerCommand(UUID.randomUUID(), kind, requestId, player));
    }

    void advance(Duration d) {
        clock.now = clock.now.plus(d);
    }
}
