package com.airlinemanager.player.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.player.application.port.in.CreatePlayerForUserAccountUseCase;
import com.airlinemanager.player.application.port.in.GetPlayerProfileQuery;
import com.airlinemanager.player.application.port.in.UpdatePlayerProfileUseCase;
import com.airlinemanager.player.application.port.out.PlayerRepository;
import com.airlinemanager.player.application.port.out.ProcessedEvents;
import com.airlinemanager.player.application.service.CreatePlayerForUserAccountService;
import com.airlinemanager.player.application.service.GetPlayerProfileService;
import com.airlinemanager.player.application.service.UpdatePlayerProfileService;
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
    CreatePlayerForUserAccountUseCase createPlayerForUserAccountUseCase(PlayerRepository players,
                                                                        ProcessedEvents processedEvents,
                                                                        DomainEventPublisher eventPublisher,
                                                                        Clock clock) {
        return new CreatePlayerForUserAccountService(players, processedEvents, eventPublisher, clock);
    }

    @Bean
    UpdatePlayerProfileUseCase updatePlayerProfileUseCase(PlayerRepository players,
                                                          DomainEventPublisher eventPublisher,
                                                          Clock clock) {
        return new UpdatePlayerProfileService(players, eventPublisher, clock);
    }

    @Bean
    GetPlayerProfileQuery getPlayerProfileQuery(PlayerRepository players) {
        return new GetPlayerProfileService(players);
    }
}
