package com.airlinemanager.operations.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.operations.application.port.in.CancelOverdueStudiesUseCase;
import com.airlinemanager.operations.application.port.in.ChangeFaresUseCase;
import com.airlinemanager.operations.application.port.in.GetMarketsQuery;
import com.airlinemanager.operations.application.port.in.GetResultsQuery;
import com.airlinemanager.operations.application.port.in.GetStudyQuery;
import com.airlinemanager.operations.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateFlownAircraftUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.operations.application.port.in.RequestAuditUseCase;
import com.airlinemanager.operations.application.port.in.RequestSimulationUseCase;
import com.airlinemanager.operations.application.port.in.SettleGameDaysUseCase;
import com.airlinemanager.operations.application.port.out.AirportCatalogue;
import com.airlinemanager.operations.application.port.out.DailyResultRepository;
import com.airlinemanager.operations.application.port.out.DemandPenaltyHistory;
import com.airlinemanager.operations.application.port.out.FlownAircraftReplica;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.application.port.out.ProcessedEvents;
import com.airlinemanager.operations.application.port.out.StudyDiscountRepository;
import com.airlinemanager.operations.application.port.in.ApplyStudyDiscountsUseCase;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.application.port.out.SettlementCursors;
import com.airlinemanager.operations.application.service.ApplyStudyDiscountsService;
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
import com.airlinemanager.operations.application.port.in.ChangeSpendingLevelUseCase;
import com.airlinemanager.operations.application.port.in.GetCharacteristicsQuery;
import com.airlinemanager.operations.application.port.in.ReplicateAllocationsUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateLoanChargesUseCase;
import com.airlinemanager.operations.application.port.in.ReplicatePayrollRateUseCase;
import com.airlinemanager.operations.application.port.out.CharacteristicAllocations;
import com.airlinemanager.operations.application.port.out.LoanChargeReplica;
import com.airlinemanager.operations.application.port.out.PayrollRateReplica;
import com.airlinemanager.operations.application.port.out.SpendingLevels;
import com.airlinemanager.operations.application.service.ChangeSpendingLevelService;
import com.airlinemanager.operations.application.service.DayCharacteristics;
import com.airlinemanager.operations.application.port.in.ChangeServiceSettingUseCase;
import com.airlinemanager.operations.application.port.in.GetServicesQuery;
import com.airlinemanager.operations.application.port.in.ReplicateServiceUnlocksUseCase;
import com.airlinemanager.operations.application.port.out.ServiceSettingsRepository;
import com.airlinemanager.operations.application.port.out.TrainingPointsHistory;
import com.airlinemanager.operations.application.port.in.ReplicateDemandPenaltyUseCase;
import com.airlinemanager.operations.application.port.in.ReplicateTrainingPointsUseCase;
import com.airlinemanager.operations.application.service.ReplicateDemandPenaltyService;
import com.airlinemanager.operations.application.service.ReplicateTrainingPointsService;
import com.airlinemanager.operations.application.port.out.ServiceUnlocks;
import com.airlinemanager.operations.application.service.ChangeServiceSettingService;
import com.airlinemanager.operations.application.service.GetServicesService;
import com.airlinemanager.operations.application.service.ReplicateServiceUnlocksService;
import com.airlinemanager.operations.application.service.GetCharacteristicsService;
import com.airlinemanager.operations.application.service.ReplicateAllocationsService;
import com.airlinemanager.operations.application.service.ReplicateLoanChargesService;
import com.airlinemanager.operations.application.service.ReplicatePayrollRateService;
import com.airlinemanager.operations.application.service.TodayEffects;
import com.airlinemanager.operations.domain.model.CharacteristicBonusRules;
import com.airlinemanager.operations.domain.model.CharacteristicsRule;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.CostModel;
import com.airlinemanager.operations.domain.model.DaySettlement;
import com.airlinemanager.operations.application.port.in.GetForecastQuery;
import com.airlinemanager.operations.application.service.GetForecastService;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.MarketEstimator;
import com.airlinemanager.operations.domain.model.RouteDayCalculator;
import com.airlinemanager.operations.domain.model.StudyPricing;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(OperationsProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    // --- game-design rules (fail startup on bad numbers) ------------------------------------------

    @Bean
    DemandModel demandModel(OperationsProperties p) {
        OperationsProperties.Demand d = p.demand();
        OperationsProperties.FareRule f = p.fares();
        return new DemandModel(d.perSizeProduct(), d.businessPercent(), d.firstPercent(), d.flatUntilKm(),
                d.floorAtKm(), d.floorFactor(), f.base(), f.perKm(), f.businessMultiplier(), f.firstMultiplier());
    }

    @Bean
    CostModel costModel(OperationsProperties p) {
        OperationsProperties.Costs c = p.costs();
        return new CostModel(c.flightHourPerCabinUnit(), c.departureFee(), c.handlingPerPassenger());
    }

    @Bean
    RouteDayCalculator routeDayCalculator(DemandModel demand, CostModel costs) {
        return new RouteDayCalculator(demand, costs);
    }

    @Bean
    MarketEstimator marketEstimator(RouteDayCalculator calculator) {
        return new MarketEstimator(calculator);
    }

    @Bean
    DaySettlement daySettlement(RouteDayCalculator calculator) {
        return new DaySettlement(calculator);
    }

    @Bean
    CharacteristicsRule characteristicsRule(OperationsProperties p) {
        OperationsProperties.Characteristics c = p.characteristicsOrDefaults();
        return new CharacteristicsRule(new CharacteristicBonusRules(c.valueForMoneyPercent() * 100,
                c.comfortPercent() * 100, c.reliabilityPercent() * 100, c.onboardPercent() * 100, c.extrasMax(),
                c.shortHaulLimitKm()));
    }

    @Bean
    StudyPricing studyPricing(OperationsProperties p) {
        return new StudyPricing(p.studies().simulationFee(), p.studies().auditFeePerStar());
    }

    // --- replicas ----------------------------------------------------------------------------------

    @Bean
    ReplicateRoutesUseCase replicateRoutesUseCase(RouteMarketRepository markets, SettlementCursors cursors,
                                                  GameClockRepository clocks, ProcessedEvents processedEvents,
                                                  DemandModel demand) {
        return new ReplicateRoutesService(markets, cursors, clocks, processedEvents, demand);
    }

    @Bean
    ReplicateFlownAircraftUseCase replicateFlownAircraftUseCase(FlownAircraftReplica replica, GameClockRepository clocks,
                                                                ProcessedEvents processedEvents) {
        return new ReplicateFlownAircraftService(replica, clocks, processedEvents);
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    // --- markets -----------------------------------------------------------------------------------

    @Bean
    MarketViews marketViews(FlownAircraftReplica replica, MarketEstimator estimator, OperationsProperties p,
                            TodayEffects todayEffects) {
        return new MarketViews(replica, estimator, p.fareChangeCooldown(), todayEffects);
    }

    // --- characteristics and spending level (round 9, B3 to B5) -------------------------------------

    @Bean
    DayCharacteristics dayCharacteristics(FlownAircraftReplica replica, RouteMarketRepository markets,
                                          SpendingLevels spending, CharacteristicAllocations allocations,
                                          ServiceSettingsRepository services, TrainingPointsHistory training,
                                          DemandPenaltyHistory penalties, DaySettlement daySettlement,
                                          CharacteristicsRule rule) {
        return new DayCharacteristics(replica, markets, spending, allocations, services, training, penalties,
                daySettlement, rule);
    }

    // --- staff training points (round 12 part 1, T-f; training agent) -----------------------------

    @Bean
    ReplicateTrainingPointsUseCase replicateTrainingPointsUseCase(TrainingPointsHistory history,
                                                                  GameClockRepository clocks,
                                                                  ProcessedEvents processedEvents) {
        return new ReplicateTrainingPointsService(history, clocks, processedEvents);
    }

    // --- cargo demand penalty (round 13 part 2, U-d; cargo upstream agent) --------------------------

    @Bean
    ReplicateDemandPenaltyUseCase replicateDemandPenaltyUseCase(DemandPenaltyHistory history,
                                                                GameClockRepository clocks,
                                                                ProcessedEvents processedEvents) {
        return new ReplicateDemandPenaltyService(history, clocks, processedEvents);
    }

    // --- structural forecast (round 12 part 2, M-c; finance agent) ---------------------------------

    @Bean
    GetForecastQuery getForecastQuery(DayCharacteristics dayCharacteristics, DaySettlement daySettlement,
                                      DailyResultRepository results, LoanChargeReplica loans,
                                      PayrollRateReplica payroll, GameClockRepository clocks, Clock clock) {
        return new GetForecastService(dayCharacteristics, daySettlement, results, loans, payroll, clocks, clock);
    }

    // --- services (round 11, S-b to S-d) ------------------------------------------------------------

    @Bean
    GetServicesQuery getServicesQuery(ServiceSettingsRepository settings, ServiceUnlocks unlocks,
                                      GameClockRepository clocks, OperationsProperties p, Clock clock) {
        return new GetServicesService(settings, unlocks, clocks, p.serviceCooldown(), clock);
    }

    @Bean
    ChangeServiceSettingUseCase changeServiceSettingUseCase(ServiceSettingsRepository settings, ServiceUnlocks unlocks,
                                                            GameClockRepository clocks, OperationsProperties p,
                                                            Clock clock) {
        return new ChangeServiceSettingService(settings, unlocks, clocks, p.serviceCooldown(), clock);
    }

    @Bean
    ReplicateServiceUnlocksUseCase replicateServiceUnlocksUseCase(ServiceUnlocks unlocks,
                                                                  ProcessedEvents processedEvents) {
        return new ReplicateServiceUnlocksService(unlocks, processedEvents);
    }

    /** The market view shows today's effects; before the game clock starts, none. */
    @Bean
    TodayEffects todayEffects(DayCharacteristics dayCharacteristics, GameClockRepository clocks, Clock clock) {
        return playerId -> {
            var gameClock = clocks.current();
            if (!gameClock.isStarted()) {
                return com.airlinemanager.operations.domain.model.DayEffects.NEUTRAL;
            }
            return dayCharacteristics.of(playerId, GameCalendar.dayOf(gameClock.gameTimeAt(clock.instant()))).effects();
        };
    }

    @Bean
    GetCharacteristicsQuery getCharacteristicsQuery(DayCharacteristics dayCharacteristics, SpendingLevels spending,
                                                    CharacteristicAllocations allocations, GameClockRepository clocks,
                                                    OperationsProperties p, Clock clock) {
        return new GetCharacteristicsService(dayCharacteristics, spending, allocations, clocks, p.spendingCooldown(),
                clock);
    }

    @Bean
    ChangeSpendingLevelUseCase changeSpendingLevelUseCase(SpendingLevels spending, GameClockRepository clocks,
                                                          OperationsProperties p, Clock clock) {
        return new ChangeSpendingLevelService(spending, clocks, p.spendingCooldown(), clock);
    }

    @Bean
    ReplicateLoanChargesUseCase replicateLoanChargesUseCase(LoanChargeReplica replica,
                                                            ProcessedEvents processedEvents) {
        return new ReplicateLoanChargesService(replica, processedEvents);
    }

    @Bean
    ReplicatePayrollRateUseCase replicatePayrollRateUseCase(PayrollRateReplica replica,
                                                            ProcessedEvents processedEvents) {
        return new ReplicatePayrollRateService(replica, processedEvents);
    }

    @Bean
    ReplicateAllocationsUseCase replicateAllocationsUseCase(CharacteristicAllocations allocations,
                                                            ProcessedEvents processedEvents) {
        return new ReplicateAllocationsService(allocations, processedEvents);
    }

    @Bean
    GetMarketsQuery getMarketsQuery(RouteMarketRepository markets, MarketViews views) {
        return new GetMarketsService(markets, views);
    }

    @Bean
    ChangeFaresUseCase changeFaresUseCase(RouteMarketRepository markets, MarketViews views,
                                          DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                          DemandModel demand, OperationsProperties p, Clock clock) {
        return new ChangeFaresService(markets, views, eventPublisher, clocks, demand, p.fareChangeCooldown(), clock);
    }

    // --- studies -----------------------------------------------------------------------------------

    @Bean
    RequestSimulationUseCase requestSimulationUseCase(RouteMarketRepository markets, MarketStudyRepository studies,
                                                      DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                                      StudyDiscountRepository discounts, DemandModel demand,
                                                      StudyPricing pricing, Clock clock) {
        return new RequestSimulationService(markets, studies, eventPublisher, clocks, discounts, demand, pricing, clock);
    }

    @Bean
    AuditRequester auditRequester(MarketStudyRepository studies, DomainEventPublisher eventPublisher,
                                  GameClockRepository clocks, StudyDiscountRepository discounts,
                                  StudyPricing pricing, Clock clock) {
        return new AuditRequester(studies, eventPublisher, clocks, discounts, pricing, clock);
    }

    @Bean
    ApplyStudyDiscountsUseCase applyStudyDiscountsUseCase(StudyDiscountRepository discounts,
                                                          ProcessedEvents processedEvents) {
        return new ApplyStudyDiscountsService(discounts, processedEvents);
    }

    @Bean
    RequestAuditUseCase requestAuditUseCase(AirportCatalogue airports, AuditRequester requester) {
        return new RequestAuditService(airports, requester);
    }

    @Bean
    GetStudyQuery getStudyQuery(MarketStudyRepository studies, GameClockRepository clocks, Clock clock) {
        return new GetStudyService(studies, clocks, clock);
    }

    @Bean
    CancelOverdueStudiesUseCase cancelOverdueStudiesUseCase(MarketStudyRepository studies,
                                                            DomainEventPublisher eventPublisher, Clock clock,
                                                            OperationsProperties p) {
        return new StudyTimeoutService(studies, eventPublisher, clock, p.studies().paymentTimeout());
    }

    // --- results and settlement --------------------------------------------------------------------

    @Bean
    GetResultsQuery getResultsQuery(DailyResultRepository results) {
        return new GetResultsService(results);
    }

    @Bean
    SettleGameDaysUseCase settleGameDaysUseCase(SettlementCursors cursors, DailyResultRepository results,
                                                DayCharacteristics dayCharacteristics, LoanChargeReplica loans,
                                                PayrollRateReplica payroll,
                                                DomainEventPublisher eventPublisher, DaySettlement daySettlement,
                                                GameClockRepository clocks, Clock clock, OperationsProperties p) {
        return new SettlementService(cursors, results, dayCharacteristics, loans, payroll, eventPublisher, daySettlement,
                clocks, clock, p.settlementCatchUpDays());
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(DailyResultRepository results, SettlementCursors cursors,
                                                        MarketStudyRepository studies, FlownAircraftReplica replica,
                                                        ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, MarketEstimator estimator,
                                                        GameClockRepository clocks, Clock clock) {
        return new HandleWalletAnswerService(results, cursors, studies, replica, processedEvents, eventPublisher,
                estimator, clocks, clock);
    }
}
