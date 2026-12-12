package com.airlinemanager.research.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.research.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.research.application.port.in.CancelOverduePaymentsUseCase;
import com.airlinemanager.research.application.port.in.CompleteResearchUseCase;
import com.airlinemanager.research.application.port.in.CreditDailyBudgetsUseCase;
import com.airlinemanager.research.application.port.in.GetLabQuery;
import com.airlinemanager.research.application.port.in.GetResearchQuery;
import com.airlinemanager.research.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.research.application.port.in.OpenResearchProfileUseCase;
import com.airlinemanager.research.application.port.in.RequestLabConversionUseCase;
import com.airlinemanager.research.application.port.in.StartResearchUseCase;
import com.airlinemanager.research.application.port.out.GameClockRepository;
import com.airlinemanager.research.application.port.out.LabConversionRepository;
import com.airlinemanager.research.application.port.out.PlayerResearchRepository;
import com.airlinemanager.research.application.port.out.ProcessedEvents;
import com.airlinemanager.research.application.port.out.ResearchCatalogue;
import com.airlinemanager.research.application.port.out.ResearchCursors;
import com.airlinemanager.research.application.service.BudgetService;
import com.airlinemanager.research.application.service.CacheGameClockService;
import com.airlinemanager.research.application.service.CompletionService;
import com.airlinemanager.research.application.service.GetLabService;
import com.airlinemanager.research.application.service.GetResearchService;
import com.airlinemanager.research.application.service.HandleWalletAnswerService;
import com.airlinemanager.research.application.service.OpenResearchProfileService;
import com.airlinemanager.research.application.service.PaymentTimeoutService;
import com.airlinemanager.research.application.service.ProfileOpener;
import com.airlinemanager.research.application.service.RequestLabConversionService;
import com.airlinemanager.research.application.service.StartResearchService;
import com.airlinemanager.research.domain.model.DailyBudget;
import com.airlinemanager.research.domain.model.DurationScale;
import com.airlinemanager.research.domain.model.LabLimits;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(ResearchProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    // --- game-design rules (fail startup on bad numbers) ------------------------------------------

    @Bean
    DailyBudget dailyBudget(ResearchProperties p) {
        return new DailyBudget(p.budget().base(), p.budget().perLabLevel());
    }

    @Bean
    LabLimits labLimits(ResearchProperties p) {
        return new LabLimits(p.lab().minRp(), p.lab().maxRpPerLevel());
    }

    @Bean
    DurationScale durationScale(ResearchProperties p) {
        return new DurationScale(p.durationDivisor());
    }

    @Bean
    ProfileOpener profileOpener(PlayerResearchRepository researches, ResearchCursors cursors) {
        return new ProfileOpener(researches, cursors);
    }

    // --- listeners ---------------------------------------------------------------------------------

    @Bean
    OpenResearchProfileUseCase openResearchProfileUseCase(ProfileOpener opener, ProcessedEvents processedEvents,
                                                          Clock clock) {
        return new OpenResearchProfileService(opener, processedEvents, clock);
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(PlayerResearchRepository researches,
                                                        LabConversionRepository conversions,
                                                        ResearchCatalogue catalogue, ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, DurationScale scale,
                                                        Clock clock) {
        return new HandleWalletAnswerService(researches, conversions, catalogue, processedEvents, eventPublisher, scale,
                clock);
    }

    // --- research ----------------------------------------------------------------------------------

    @Bean
    GetResearchQuery getResearchQuery(PlayerResearchRepository researches, ResearchCatalogue catalogue,
                                      DailyBudget budget, DurationScale scale, Clock clock) {
        return new GetResearchService(researches, catalogue, budget, scale, clock);
    }

    @Bean
    StartResearchUseCase startResearchUseCase(PlayerResearchRepository researches, ProfileOpener opener,
                                              ResearchCatalogue catalogue, DomainEventPublisher eventPublisher,
                                              DurationScale scale, Clock clock) {
        return new StartResearchService(researches, opener, catalogue, eventPublisher, scale, clock);
    }

    // --- Lab ---------------------------------------------------------------------------------------

    @Bean
    GetLabQuery getLabQuery(LabConversionRepository conversions, PlayerResearchRepository researches,
                            ResearchCatalogue catalogue, GameClockRepository clocks, LabLimits limits, Clock clock) {
        return new GetLabService(conversions, researches, catalogue, clocks, limits, clock);
    }

    @Bean
    RequestLabConversionUseCase requestLabConversionUseCase(LabConversionRepository conversions,
                                                            PlayerResearchRepository researches, ProfileOpener opener,
                                                            ResearchCatalogue catalogue, GameClockRepository clocks,
                                                            DomainEventPublisher eventPublisher, LabLimits limits,
                                                            Clock clock) {
        return new RequestLabConversionService(conversions, researches, opener, catalogue, clocks, eventPublisher,
                limits, clock);
    }

    // --- jobs --------------------------------------------------------------------------------------

    @Bean
    CreditDailyBudgetsUseCase creditDailyBudgetsUseCase(ResearchCursors cursors, PlayerResearchRepository researches,
                                                        ResearchCatalogue catalogue, GameClockRepository clocks,
                                                        DomainEventPublisher eventPublisher, DailyBudget budget,
                                                        Clock clock, ResearchProperties p) {
        return new BudgetService(cursors, researches, catalogue, clocks, eventPublisher, budget, clock,
                p.budget().catchUpDays());
    }

    @Bean
    CompleteResearchUseCase completeResearchUseCase(PlayerResearchRepository researches, ResearchCatalogue catalogue,
                                                    DomainEventPublisher eventPublisher, Clock clock) {
        return new CompletionService(researches, catalogue, eventPublisher, clock);
    }

    @Bean
    CancelOverduePaymentsUseCase cancelOverduePaymentsUseCase(PlayerResearchRepository researches,
                                                              LabConversionRepository conversions,
                                                              DomainEventPublisher eventPublisher, Clock clock,
                                                              ResearchProperties p) {
        return new PaymentTimeoutService(researches, conversions, eventPublisher, clock, p.paymentTimeout());
    }
}
