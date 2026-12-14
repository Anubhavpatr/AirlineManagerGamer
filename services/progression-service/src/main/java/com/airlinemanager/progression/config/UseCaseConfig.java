package com.airlinemanager.progression.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.progression.application.port.in.AllocateCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.BuildRankingUseCase;
import com.airlinemanager.progression.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.progression.application.port.in.GetCharacteristicPointsQuery;
import com.airlinemanager.progression.application.port.in.GetRankingQuery;
import com.airlinemanager.progression.application.port.in.GetStandingQuery;
import com.airlinemanager.progression.application.port.in.GrantCharacteristicPointsUseCase;
import com.airlinemanager.progression.application.port.in.PublishRanksUseCase;
import com.airlinemanager.progression.application.port.in.RecordDailyResultUseCase;
import com.airlinemanager.progression.application.port.in.ReplicatePlayerNameUseCase;
import com.airlinemanager.progression.application.port.out.CharacteristicPointsRepository;
import com.airlinemanager.progression.application.port.out.GameClockRepository;
import com.airlinemanager.progression.application.port.out.PlayerNames;
import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import com.airlinemanager.progression.application.port.out.RankingStore;
import com.airlinemanager.progression.application.port.out.StandingRepository;
import com.airlinemanager.progression.application.service.AllocateCharacteristicPointsService;
import com.airlinemanager.progression.application.service.BuildRankingService;
import com.airlinemanager.progression.application.service.CacheGameClockService;
import com.airlinemanager.progression.application.service.GetCharacteristicPointsService;
import com.airlinemanager.progression.application.service.GetRankingService;
import com.airlinemanager.progression.application.service.GetStandingService;
import com.airlinemanager.progression.application.service.GrantCharacteristicPointsService;
import com.airlinemanager.progression.application.service.PublishRanksService;
import com.airlinemanager.progression.application.service.RecordDailyResultService;
import com.airlinemanager.progression.application.service.ReplicatePlayerNameService;
import com.airlinemanager.progression.domain.model.StarRules;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(ProgressionProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    StarRules starRules(ProgressionProperties properties) {
        return properties.starRules();
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    @Bean
    RecordDailyResultUseCase recordDailyResultUseCase(StandingRepository standings, ProcessedEvents processedEvents,
                                                      DomainEventPublisher eventPublisher, StarRules rules,
                                                      Clock clock) {
        return new RecordDailyResultService(standings, processedEvents, eventPublisher, rules, clock);
    }

    @Bean
    ReplicatePlayerNameUseCase replicatePlayerNameUseCase(PlayerNames names, ProcessedEvents processedEvents) {
        return new ReplicatePlayerNameService(names, processedEvents);
    }

    @Bean
    GrantCharacteristicPointsUseCase grantCharacteristicPointsUseCase(CharacteristicPointsRepository points,
                                                                      ProcessedEvents processedEvents, Clock clock) {
        return new GrantCharacteristicPointsService(points, processedEvents, clock);
    }

    @Bean
    AllocateCharacteristicPointsUseCase allocateCharacteristicPointsUseCase(CharacteristicPointsRepository points,
                                                                            DomainEventPublisher eventPublisher,
                                                                            Clock clock) {
        return new AllocateCharacteristicPointsService(points, eventPublisher, clock);
    }

    @Bean
    GetCharacteristicPointsQuery getCharacteristicPointsQuery(CharacteristicPointsRepository points) {
        return new GetCharacteristicPointsService(points);
    }

    @Bean
    GetStandingQuery getStandingQuery(StandingRepository standings, StarRules rules) {
        return new GetStandingService(standings, rules);
    }

    @Bean
    GetRankingQuery getRankingQuery(RankingStore ranking, PlayerNames names) {
        return new GetRankingService(ranking, names);
    }

    @Bean
    BuildRankingUseCase buildRankingUseCase(RankingStore ranking, StandingRepository standings,
                                            GameClockRepository clocks, StarRules rules, Clock clock) {
        return new BuildRankingService(ranking, standings, clocks, rules, clock);
    }

    @Bean
    PublishRanksUseCase publishRanksUseCase(RankingStore ranking, DomainEventPublisher eventPublisher, Clock clock) {
        return new PublishRanksService(ranking, eventPublisher, clock);
    }
}
