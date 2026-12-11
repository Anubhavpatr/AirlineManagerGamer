package com.airlinemanager.homeview.config;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.in.ProjectGameWorldUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectPlayerUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.application.service.GetGameTimeService;
import com.airlinemanager.homeview.application.service.GetHomeDashboardService;
import com.airlinemanager.homeview.application.service.ProjectGameWorldService;
import com.airlinemanager.homeview.application.service.ProjectPlayerService;
import com.airlinemanager.homeview.application.service.ProjectWalletService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ProjectPlayerUseCase projectPlayerUseCase(HomeDashboardRepository dashboards, ProcessedEvents processedEvents,
                                              Clock clock) {
        return new ProjectPlayerService(dashboards, processedEvents, clock);
    }

    @Bean
    ProjectWalletUseCase projectWalletUseCase(HomeDashboardRepository dashboards, ProcessedEvents processedEvents,
                                              Clock clock) {
        return new ProjectWalletService(dashboards, processedEvents, clock);
    }

    @Bean
    GetHomeDashboardQuery getHomeDashboardQuery(HomeDashboardRepository dashboards) {
        return new GetHomeDashboardService(dashboards);
    }

    @Bean
    ProjectGameWorldUseCase projectGameWorldUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new ProjectGameWorldService(clocks, processedEvents);
    }

    @Bean
    GetGameTimeQuery getGameTimeQuery(GameClockRepository clocks, Clock clock) {
        return new GetGameTimeService(clocks, clock);
    }
}
