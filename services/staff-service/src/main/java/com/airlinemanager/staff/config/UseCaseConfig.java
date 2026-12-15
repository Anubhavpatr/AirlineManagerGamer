package com.airlinemanager.staff.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.staff.application.port.in.ApplyResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.staff.application.port.in.GetWorkforceQuery;
import com.airlinemanager.staff.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.staff.application.port.in.HireStaffUseCase;
import com.airlinemanager.staff.application.port.in.PayPayrollUseCase;
import com.airlinemanager.staff.application.port.in.RecordAssetUseCase;
import com.airlinemanager.staff.application.port.in.RecordResearchPerksUseCase;
import com.airlinemanager.staff.application.port.in.RetireStaffUseCase;
import com.airlinemanager.staff.application.port.in.TimeOutHiringsUseCase;
import com.airlinemanager.staff.application.port.in.TimeOutTrainingsUseCase;
import com.airlinemanager.staff.application.port.in.TrainStaffUseCase;
import com.airlinemanager.staff.application.port.out.GameClockRepository;
import com.airlinemanager.staff.application.port.out.PayrollRepository;
import com.airlinemanager.staff.application.port.out.ProcessedEvents;
import com.airlinemanager.staff.application.port.out.ResearchPerkRepository;
import com.airlinemanager.staff.application.port.out.StaffedAssets;
import com.airlinemanager.staff.application.port.out.WorkforcePayroll;
import com.airlinemanager.staff.application.port.out.WorkforceRepository;
import com.airlinemanager.staff.application.service.ApplyResearchPerksService;
import com.airlinemanager.staff.application.service.CacheGameClockService;
import com.airlinemanager.staff.application.service.GetWorkforceService;
import com.airlinemanager.staff.application.service.HandleWalletAnswerService;
import com.airlinemanager.staff.application.service.HireStaffService;
import com.airlinemanager.staff.application.service.HiringTimeoutService;
import com.airlinemanager.staff.application.service.PayrollService;
import com.airlinemanager.staff.application.service.PlayerTerms;
import com.airlinemanager.staff.application.service.RecordAssetService;
import com.airlinemanager.staff.application.service.RecordResearchPerksService;
import com.airlinemanager.staff.application.service.RetireStaffService;
import com.airlinemanager.staff.application.service.TrainStaffService;
import com.airlinemanager.staff.application.service.TrainingTimeoutService;
import com.airlinemanager.staff.domain.model.TrainingCosts;
import com.airlinemanager.staff.domain.model.Wages;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(StaffProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Wages wages(StaffProperties properties) {
        return properties.domainWages();
    }

    @Bean
    TrainingCosts trainingCosts(StaffProperties properties) {
        return properties.domainTrainingCosts();
    }

    @Bean
    PlayerTerms playerTerms(Wages wages, TrainingCosts costs, ResearchPerkRepository perks) {
        return new PlayerTerms(wages, costs, perks);
    }

    @Bean
    RecordResearchPerksUseCase recordResearchPerksUseCase(ResearchPerkRepository perks,
                                                          ProcessedEvents processedEvents) {
        return new RecordResearchPerksService(perks, processedEvents);
    }

    @Bean
    ApplyResearchPerksUseCase applyResearchPerksUseCase(WorkforceRepository workforces,
                                                        DomainEventPublisher eventPublisher, PlayerTerms terms,
                                                        Clock clock) {
        return new ApplyResearchPerksService(workforces, eventPublisher, terms, clock);
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    @Bean
    RecordAssetUseCase recordAssetUseCase(WorkforceRepository workforces, StaffedAssets assets,
                                          PayrollRepository payroll, ProcessedEvents processedEvents,
                                          DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                          PlayerTerms terms,
                                          Clock clock) {
        return new RecordAssetService(workforces, assets, payroll, processedEvents, eventPublisher, clocks, terms,
                clock);
    }

    @Bean
    HireStaffUseCase hireStaffUseCase(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                                      PlayerTerms terms, Clock clock) {
        return new HireStaffService(workforces, eventPublisher, terms, clock);
    }

    @Bean
    RetireStaffUseCase retireStaffUseCase(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                                          PlayerTerms terms, Clock clock) {
        return new RetireStaffService(workforces, eventPublisher, terms, clock);
    }

    @Bean
    GetWorkforceQuery getWorkforceQuery(WorkforceRepository workforces, PlayerTerms terms) {
        return new GetWorkforceService(workforces, terms);
    }

    @Bean
    TrainStaffUseCase trainStaffUseCase(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                                        PlayerTerms terms, Clock clock) {
        return new TrainStaffService(workforces, eventPublisher, terms, clock);
    }

    @Bean
    TimeOutTrainingsUseCase timeOutTrainingsUseCase(WorkforceRepository workforces,
                                                    DomainEventPublisher eventPublisher, Clock clock,
                                                    StaffProperties properties) {
        return new TrainingTimeoutService(workforces, eventPublisher, clock, properties.timeout());
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(WorkforceRepository workforces, PayrollRepository payroll,
                                                        ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, PlayerTerms terms,
                                                        Clock clock) {
        return new HandleWalletAnswerService(workforces, payroll, processedEvents, eventPublisher, terms, clock);
    }

    @Bean
    TimeOutHiringsUseCase timeOutHiringsUseCase(WorkforceRepository workforces, DomainEventPublisher eventPublisher,
                                                Clock clock, StaffProperties properties) {
        return new HiringTimeoutService(workforces, eventPublisher, clock, properties.timeout());
    }

    @Bean
    PayPayrollUseCase payPayrollUseCase(PayrollRepository payroll, WorkforcePayroll workforcePayroll,
                                        DomainEventPublisher eventPublisher, GameClockRepository clocks, Clock clock) {
        return new PayrollService(payroll, workforcePayroll, eventPublisher, clocks, clock);
    }
}
