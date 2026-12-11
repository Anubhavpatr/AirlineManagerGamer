package com.airlinemanager.world.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.application.service.GetAirportService;
import com.airlinemanager.world.application.service.GetGameClockService;
import com.airlinemanager.world.application.service.ListAirportsService;
import com.airlinemanager.world.application.service.StartGameWorldService;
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
    StartGameWorldUseCase startGameWorldUseCase(GameWorldRepository worlds, DomainEventPublisher eventPublisher,
                                                Clock clock) {
        return new StartGameWorldService(worlds, eventPublisher, clock);
    }

    @Bean
    GetGameClockQuery getGameClockQuery(GameWorldRepository worlds, Clock clock) {
        return new GetGameClockService(worlds, clock);
    }

    @Bean
    ListAirportsQuery listAirportsQuery(AirportRepository airports) {
        return new ListAirportsService(airports);
    }

    @Bean
    GetAirportQuery getAirportQuery(AirportRepository airports) {
        return new GetAirportService(airports);
    }
}
