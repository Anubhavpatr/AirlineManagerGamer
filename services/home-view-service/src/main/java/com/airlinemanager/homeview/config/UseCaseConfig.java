package com.airlinemanager.homeview.config;

import com.airlinemanager.homeview.application.port.in.GetGameTimeQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeDashboardQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeFleetQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeHubsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeOperationsQuery;
import com.airlinemanager.homeview.application.port.in.GetHomeStandingQuery;
import com.airlinemanager.homeview.application.port.in.ProjectStandingUseCase;
import com.airlinemanager.homeview.application.port.out.HomeStandingRepository;
import com.airlinemanager.homeview.application.service.GetHomeStandingService;
import com.airlinemanager.homeview.application.service.ProjectStandingService;
import com.airlinemanager.homeview.application.port.in.GetHomeRoutesQuery;
import com.airlinemanager.homeview.application.port.in.ProjectFleetUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectGameWorldUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectHubUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectOperationsUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectPlayerUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectRouteUseCase;
import com.airlinemanager.homeview.application.port.in.ProjectWalletUseCase;
import com.airlinemanager.homeview.application.port.out.GameClockRepository;
import com.airlinemanager.homeview.application.port.out.HomeDashboardRepository;
import com.airlinemanager.homeview.application.port.out.HomeFleetRepository;
import com.airlinemanager.homeview.application.port.out.HomeHubRepository;
import com.airlinemanager.homeview.application.port.out.HomeOperationsRepository;
import com.airlinemanager.homeview.application.port.out.HomeRouteRepository;
import com.airlinemanager.homeview.application.port.out.ProcessedEvents;
import com.airlinemanager.homeview.application.service.GetGameTimeService;
import com.airlinemanager.homeview.application.service.GetHomeDashboardService;
import com.airlinemanager.homeview.application.service.GetHomeFleetService;
import com.airlinemanager.homeview.application.service.GetHomeHubsService;
import com.airlinemanager.homeview.application.service.GetHomeOperationsService;
import com.airlinemanager.homeview.application.service.GetHomeRoutesService;
import com.airlinemanager.homeview.application.service.ProjectFleetService;
import com.airlinemanager.homeview.application.service.ProjectGameWorldService;
import com.airlinemanager.homeview.application.service.ProjectHubService;
import com.airlinemanager.homeview.application.service.ProjectOperationsService;
import com.airlinemanager.homeview.application.service.ProjectPlayerService;
import com.airlinemanager.homeview.application.service.ProjectRouteService;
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

    @Bean
    ProjectRouteUseCase projectRouteUseCase(HomeRouteRepository routes, ProcessedEvents processedEvents) {
        return new ProjectRouteService(routes, processedEvents);
    }

    @Bean
    GetHomeRoutesQuery getHomeRoutesQuery(HomeRouteRepository routes) {
        return new GetHomeRoutesService(routes);
    }

    @Bean
    ProjectFleetUseCase projectFleetUseCase(HomeFleetRepository fleets, ProcessedEvents processedEvents) {
        return new ProjectFleetService(fleets, processedEvents);
    }

    @Bean
    GetHomeFleetQuery getHomeFleetQuery(HomeFleetRepository fleets) {
        return new GetHomeFleetService(fleets);
    }

    @Bean
    ProjectHubUseCase projectHubUseCase(HomeHubRepository hubs, ProcessedEvents processedEvents) {
        return new ProjectHubService(hubs, processedEvents);
    }

    @Bean
    GetHomeHubsQuery getHomeHubsQuery(HomeHubRepository hubs) {
        return new GetHomeHubsService(hubs);
    }

    @Bean
    ProjectOperationsUseCase projectOperationsUseCase(HomeOperationsRepository operations,
                                                      ProcessedEvents processedEvents) {
        return new ProjectOperationsService(operations, processedEvents);
    }

    @Bean
    ProjectStandingUseCase projectStandingUseCase(HomeStandingRepository standings, ProcessedEvents processedEvents) {
        return new ProjectStandingService(standings, processedEvents);
    }

    @Bean
    GetHomeStandingQuery getHomeStandingQuery(HomeStandingRepository standings) {
        return new GetHomeStandingService(standings);
    }

    @Bean
    GetHomeOperationsQuery getHomeOperationsQuery(HomeOperationsRepository operations) {
        return new GetHomeOperationsService(operations);
    }
}
