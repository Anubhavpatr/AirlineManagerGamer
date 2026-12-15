package com.airlinemanager.operations.application;

import com.airlinemanager.operations.application.port.in.AircraftAssignedFact;
import com.airlinemanager.operations.application.port.in.AircraftUnassignedFact;
import com.airlinemanager.operations.application.port.in.DayOutcome;
import com.airlinemanager.operations.application.port.in.RouteClosedFact;
import com.airlinemanager.operations.application.port.in.RouteOpenedFact;
import com.airlinemanager.operations.application.port.in.WalletAnswerCommand;
import com.airlinemanager.operations.application.service.AuditRequester;
import com.airlinemanager.operations.application.service.CacheGameClockService;
import com.airlinemanager.operations.application.service.ChangeFaresService;
import com.airlinemanager.operations.application.service.GetMarketsService;
import com.airlinemanager.operations.application.service.GetResultsService;
import com.airlinemanager.operations.application.service.GetStudyService;
import com.airlinemanager.operations.application.service.HandleWalletAnswerService;
import com.airlinemanager.operations.application.service.MarketViews;
import com.airlinemanager.operations.application.service.ReplicateFlownAircraftService;
import com.airlinemanager.operations.application.service.ReplicateRoutesService;
import com.airlinemanager.operations.application.service.RequestAuditService;
import com.airlinemanager.operations.application.service.RequestSimulationService;
import com.airlinemanager.operations.application.service.SettlementService;
import com.airlinemanager.operations.application.service.StudyTimeoutService;
import com.airlinemanager.operations.domain.model.AircraftId;
import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.domain.model.GameClock;
import com.airlinemanager.operations.domain.model.MarketSize;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.Seats;
import com.airlinemanager.operations.domain.model.WeeklyDepartures;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static com.airlinemanager.operations.domain.Fixtures.CALCULATOR;
import static com.airlinemanager.operations.domain.Fixtures.DEMAND;
import static com.airlinemanager.operations.domain.Fixtures.ESTIMATOR;
import static com.airlinemanager.operations.domain.Fixtures.FROM;
import static com.airlinemanager.operations.domain.Fixtures.HUB;
import static com.airlinemanager.operations.domain.Fixtures.PRICING;
import static com.airlinemanager.operations.domain.Fixtures.TO;

/**
 * Every use case wired to in-memory fakes. Game time runs at speed 1 from Monday 2026-12-14 00:00, and
 * the real clock starts at game Monday 10:00.
 */
final class OperationsHarness {

    static final Instant GAME_EPOCH = Instant.parse("2026-12-14T00:00:00Z");
    static final Instant REAL_START = Instant.parse("2026-01-01T00:00:00Z");
    static final Duration COOLDOWN = Duration.ofDays(1);
    static final Duration PAYMENT_TIMEOUT = Duration.ofMinutes(10);
    static final int CATCH_UP_DAYS = 7;

    final InMemoryFakes.Events events = new InMemoryFakes.Events();
    final InMemoryFakes.Inbox inbox = new InMemoryFakes.Inbox();
    final InMemoryFakes.MutableClock clock = new InMemoryFakes.MutableClock(REAL_START.plus(Duration.ofHours(10)));
    final InMemoryFakes.Clocks clocks = new InMemoryFakes.Clocks();
    final InMemoryFakes.Markets markets = new InMemoryFakes.Markets();
    final InMemoryFakes.Replica replica = new InMemoryFakes.Replica();
    final InMemoryFakes.Cursors cursors = new InMemoryFakes.Cursors();
    final InMemoryFakes.Results results = new InMemoryFakes.Results();
    final InMemoryFakes.Studies studies = new InMemoryFakes.Studies();
    final InMemoryFakes.Airports airports = new InMemoryFakes.Airports();
    final InMemoryFakes.Discounts discounts = new InMemoryFakes.Discounts();
    final InMemoryFakes.LoanCharges loanCharges = new InMemoryFakes.LoanCharges();
    final InMemoryFakes.PayrollRates payrollRates = new InMemoryFakes.PayrollRates();
    final InMemoryFakes.Spending spending = new InMemoryFakes.Spending();
    final InMemoryFakes.Allocations allocations = new InMemoryFakes.Allocations();
    final InMemoryFakes.ServiceSettingsFake serviceSettings = new InMemoryFakes.ServiceSettingsFake();
    final InMemoryFakes.ServiceUnlocksFake serviceUnlocks = new InMemoryFakes.ServiceUnlocksFake();
    final InMemoryFakes.TrainingPointsFake trainingPoints = new InMemoryFakes.TrainingPointsFake();
    final InMemoryFakes.DemandPenaltyFake demandPenalties = new InMemoryFakes.DemandPenaltyFake();
    final DaySettlement daySettlement = new DaySettlement(CALCULATOR);
    final com.airlinemanager.operations.application.service.DayCharacteristics dayCharacteristics =
            new com.airlinemanager.operations.application.service.DayCharacteristics(replica, markets, spending,
                    allocations, serviceSettings, trainingPoints, demandPenalties, daySettlement, new com.airlinemanager.operations.domain.model.CharacteristicsRule(
                    com.airlinemanager.operations.domain.model.CharacteristicBonusRules.defaults()));

    final ReplicateRoutesService replicateRoutes = new ReplicateRoutesService(markets, cursors, clocks, inbox, DEMAND);
    final ReplicateFlownAircraftService replicateAircraft = new ReplicateFlownAircraftService(replica, clocks, inbox);
    final CacheGameClockService cacheClock = new CacheGameClockService(clocks, inbox);
    final MarketViews views = new MarketViews(replica, ESTIMATOR, COOLDOWN);
    final GetMarketsService getMarkets = new GetMarketsService(markets, views);
    final ChangeFaresService changeFares = new ChangeFaresService(markets, views, events, clocks, DEMAND, COOLDOWN,
            clock);
    final RequestSimulationService requestSimulation = new RequestSimulationService(markets, studies, events, clocks,
            discounts, DEMAND, PRICING, clock);
    final RequestAuditService requestAudit = new RequestAuditService(airports,
            new AuditRequester(studies, events, clocks, discounts, PRICING, clock));
    final com.airlinemanager.operations.application.service.ApplyStudyDiscountsService applyDiscounts =
            new com.airlinemanager.operations.application.service.ApplyStudyDiscountsService(discounts, inbox);
    final GetStudyService getStudy = new GetStudyService(studies, clocks, clock);
    final StudyTimeoutService studyTimeout = new StudyTimeoutService(studies, events, clock, PAYMENT_TIMEOUT);
    final GetResultsService getResults = new GetResultsService(results);
    final SettlementService settlement = new SettlementService(cursors, results, dayCharacteristics, loanCharges,
            payrollRates, events, daySettlement, clocks, clock, CATCH_UP_DAYS);
    final com.airlinemanager.operations.application.service.ReplicateLoanChargesService replicateLoans =
            new com.airlinemanager.operations.application.service.ReplicateLoanChargesService(loanCharges, inbox);
    final com.airlinemanager.operations.application.service.ReplicatePayrollRateService replicatePayroll =
            new com.airlinemanager.operations.application.service.ReplicatePayrollRateService(payrollRates, inbox);
    final com.airlinemanager.operations.application.service.ReplicateAllocationsService replicateAllocations =
            new com.airlinemanager.operations.application.service.ReplicateAllocationsService(allocations, inbox);
    final com.airlinemanager.operations.application.service.ChangeSpendingLevelService changeSpending =
            new com.airlinemanager.operations.application.service.ChangeSpendingLevelService(spending, clocks,
                    Duration.ofDays(1), clock);
    final com.airlinemanager.operations.application.service.GetCharacteristicsService getCharacteristics =
            new com.airlinemanager.operations.application.service.GetCharacteristicsService(dayCharacteristics,
                    spending, allocations, clocks, Duration.ofDays(1), clock);
    final com.airlinemanager.operations.application.service.ChangeServiceSettingService changeService =
            new com.airlinemanager.operations.application.service.ChangeServiceSettingService(serviceSettings,
                    serviceUnlocks, clocks, Duration.ofDays(1), clock);
    final com.airlinemanager.operations.application.service.GetServicesService getServices =
            new com.airlinemanager.operations.application.service.GetServicesService(serviceSettings, serviceUnlocks,
                    clocks, Duration.ofDays(1), clock);
    final com.airlinemanager.operations.application.service.ReplicateServiceUnlocksService replicateUnlocks =
            new com.airlinemanager.operations.application.service.ReplicateServiceUnlocksService(serviceUnlocks, inbox);
    final com.airlinemanager.operations.application.service.ReplicateTrainingPointsService replicateTraining =
            new com.airlinemanager.operations.application.service.ReplicateTrainingPointsService(trainingPoints, clocks,
                    inbox);
    final com.airlinemanager.operations.application.service.ReplicateDemandPenaltyService replicatePenalty =
            new com.airlinemanager.operations.application.service.ReplicateDemandPenaltyService(demandPenalties, clocks,
                    inbox);
    final HandleWalletAnswerService walletAnswers = new HandleWalletAnswerService(results, cursors, studies, replica,
            inbox, events, ESTIMATOR, clocks, clock);

    OperationsHarness() {
        clocks.save(new GameClock(GAME_EPOCH, REAL_START, 1, REAL_START));
    }

    Instant gameNow() {
        return clocks.current().gameTimeAt(clock.instant());
    }

    /** Moves real (and, at speed 1, game) time forward. */
    void advance(Duration d) {
        clock.advance(d);
    }

    void openRoute(RouteId route, PlayerId player) {
        replicateRoutes.routeOpened(new RouteOpenedFact(UUID.randomUUID(), clock.instant(), route, player, HUB, FROM,
                TO, 1000, new MarketSize(10), new MarketSize(10)));
    }

    void closeRoute(RouteId route, PlayerId player) {
        replicateRoutes.routeClosed(new RouteClosedFact(UUID.randomUUID(), clock.instant(), route, player));
    }

    void assign(AircraftId aircraft, PlayerId player, RouteId route, Seats seats, int cabinUnits,
                WeeklyDepartures departures) {
        replicateAircraft.aircraftAssigned(new AircraftAssignedFact(UUID.randomUUID(), clock.instant(), aircraft,
                player, route, new AircraftAssignedFact.Supply(seats, cabinUnits, 800, 1000, departures)));
    }

    void unassign(AircraftId aircraft, PlayerId player, RouteId route) {
        replicateAircraft.aircraftUnassigned(new AircraftUnassignedFact(UUID.randomUUID(), clock.instant(), aircraft,
                player, route));
    }

    /** What the settlement job does for one player: steps until nothing more is due. */
    void settleAll(PlayerId player) {
        LocalDate lastComplete = settlement.lastCompleteGameDay().orElseThrow();
        for (int i = 0; i < CATCH_UP_DAYS + 1; i++) {
            DayOutcome outcome = settlement.settleNext(player, lastComplete);
            if (!outcome.progressed()) {
                return;
            }
        }
    }

    WalletAnswerCommand answer(WalletAnswerCommand.Kind kind, RequestId requestId, PlayerId player) {
        return new WalletAnswerCommand(UUID.randomUUID(), kind, requestId, player,
                kind == WalletAnswerCommand.Kind.DEBIT_REJECTED ? "wallet.insufficient_funds" : null);
    }
}
