package com.airlinemanager.cargo.support;

import com.airlinemanager.cargo.application.port.in.CargoUnlocksFact;
import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.in.FreighterAssignedFact;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.application.port.in.RouteOpenedFact;
import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.application.port.in.WalletAnswerCommand;
import com.airlinemanager.cargo.application.service.CargoSettlementService;
import com.airlinemanager.cargo.application.service.ChangeCargoServiceService;
import com.airlinemanager.cargo.application.service.ChangeRateService;
import com.airlinemanager.cargo.application.service.GetCargoService;
import com.airlinemanager.cargo.application.service.HandleWalletAnswerService;
import com.airlinemanager.cargo.application.service.ReplicateFreightersService;
import com.airlinemanager.cargo.application.service.ReplicateRoutesService;
import com.airlinemanager.cargo.application.service.ReplicateUnlocksService;
import com.airlinemanager.cargo.domain.model.AircraftId;
import com.airlinemanager.cargo.domain.model.CargoDay;
import com.airlinemanager.cargo.domain.model.CargoTerms;
import com.airlinemanager.cargo.domain.model.CargoUnlock;
import com.airlinemanager.cargo.domain.model.GameCalendar;
import com.airlinemanager.cargo.domain.model.GameClock;
import com.airlinemanager.cargo.domain.model.Iata;
import com.airlinemanager.cargo.domain.model.MarketSize;
import com.airlinemanager.cargo.domain.model.PlayerId;
import com.airlinemanager.cargo.domain.model.RouteId;
import com.airlinemanager.cargo.domain.model.WalletAnswer;
import com.airlinemanager.cargo.domain.model.WeeklyDepartures;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The real cargo use cases on in-memory ports. Game time runs at speed 1 from {@link #MONDAY} 00:00 at {@link #START};
 * {@link #at} moves it. The example route DXB-LHR (5,492 km, sizes 10 and 10) wants 140 t a day at 609 CASH per tonne;
 * the example freighter carries 60 t and leaves every day at 08:00.
 */
public final class CargoHarness {

    public static final Instant START = Instant.parse("2026-12-14T10:00:00Z");
    public static final LocalDate MONDAY = LocalDate.parse("2026-12-14");
    public static final CargoTerms TERMS = new CargoTerms(5_492, new MarketSize(10), new MarketSize(10));
    public static final List<Integer> DAILY_AT_8 = IntStream.range(0, 7).mapToObj(d -> d * 1_440 + 480).toList();

    public final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(START);
    public final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    public final InMemoryFakes.Events events = new InMemoryFakes.Events();
    public final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks();
    public final InMemoryFakes.Markets markets = new InMemoryFakes.Markets();
    public final InMemoryFakes.Segments segments = new InMemoryFakes.Segments();
    public final InMemoryFakes.Unlocks unlocks = new InMemoryFakes.Unlocks();
    public final InMemoryFakes.Services services = new InMemoryFakes.Services();
    public final InMemoryFakes.Cursors cursors = new InMemoryFakes.Cursors();
    public final InMemoryFakes.Days days = new InMemoryFakes.Days();

    public final ReplicateRoutesUseCase routes = new ReplicateRoutesService(markets, clocks, inbox);
    public final ReplicateFreightersUseCase freighters = new ReplicateFreightersService(segments, clocks, inbox);
    public final ReplicateUnlocksUseCase research = new ReplicateUnlocksService(unlocks, cursors, clocks, inbox);
    public final HandleWalletAnswerUseCase wallet = new HandleWalletAnswerService(days, inbox);
    public final ChangeRateUseCase rates = new ChangeRateService(markets, segments, unlocks, clocks, clock);
    public final ChangeCargoServiceUseCase settings =
            new ChangeCargoServiceService(services, unlocks, clocks, events, clock);
    public final GetCargoQuery query =
            new GetCargoService(markets, segments, services, unlocks, days, clocks, clock);
    public final SettleCargoDaysUseCase settlement =
            new CargoSettlementService(cursors, days, markets, segments, services, events, clocks, clock);

    /** The game clock runs. */
    public static CargoHarness started() {
        CargoHarness h = new CargoHarness();
        h.clocks.clock = new GameClock(GameCalendar.startOf(MONDAY), START, 1, START);
        return h;
    }

    /** The world has not started: no game day. */
    public static CargoHarness notStarted() {
        return new CargoHarness();
    }

    /** Moves to {@code time} (HH:mm) of the day {@code days} after {@link #MONDAY}. */
    public CargoHarness at(int days, String time) {
        clock.now = START.plus(Duration.ofDays(days)).plus(Duration.between(java.time.LocalTime.MIDNIGHT,
                java.time.LocalTime.parse(time)));
        return this;
    }

    public CargoHarness unlock(PlayerId player) {
        return unlock(CargoUnlock.cargo(player, "GEN-CARGO-1", clock.now));
    }

    public CargoHarness unlock(CargoUnlock unlock) {
        research.researchCompleted(new CargoUnlocksFact(UUID.randomUUID(), clock.now, unlock.playerId(),
                List.of(unlock)));
        return this;
    }

    public CargoHarness route(PlayerId player, RouteId route, String from, String to) {
        routes.routeOpened(new RouteOpenedFact(UUID.randomUUID(), clock.now, route, player, new Iata(from),
                new Iata(to), TERMS));
        return this;
    }

    public CargoHarness freighter(PlayerId player, RouteId route, AircraftId aircraft) {
        freighters.freighterAssigned(new FreighterAssignedFact(UUID.randomUUID(), clock.now, aircraft, player, route,
                60, WeeklyDepartures.of(DAILY_AT_8), 1_020));
        return this;
    }

    /** One run of the settlement for one player. */
    public SettleCargoDaysUseCase.DayOutcome settle(PlayerId player) {
        return settlement.settleNext(player, settlement.lastCompleteGameDay().orElseThrow());
    }

    public HandleWalletAnswerUseCase.Outcome answer(WalletAnswer answer, CargoDay day) {
        return wallet.handle(new WalletAnswerCommand(UUID.randomUUID(), answer, day.requestId(), day.playerId()));
    }
}
