package com.airlinemanager.cargo.config;

import com.airlinemanager.cargo.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeCargoServiceUseCase;
import com.airlinemanager.cargo.application.port.in.ChangeRateUseCase;
import com.airlinemanager.cargo.application.port.in.GetCargoQuery;
import com.airlinemanager.cargo.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateFreightersUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.cargo.application.port.in.ReplicateUnlocksUseCase;
import com.airlinemanager.cargo.application.port.in.SettleCargoDaysUseCase;
import com.airlinemanager.cargo.application.port.out.CargoCursorRepository;
import com.airlinemanager.cargo.application.port.out.CargoDayRepository;
import com.airlinemanager.cargo.application.port.out.CargoMarketRepository;
import com.airlinemanager.cargo.application.port.out.CargoServicesRepository;
import com.airlinemanager.cargo.application.port.out.CargoUnlockRepository;
import com.airlinemanager.cargo.application.port.out.DomainEventPublisher;
import com.airlinemanager.cargo.application.port.out.FreighterSegments;
import com.airlinemanager.cargo.application.port.out.GameClockRepository;
import com.airlinemanager.cargo.application.port.out.ProcessedEvents;
import com.airlinemanager.cargo.application.service.CacheGameClockService;
import com.airlinemanager.cargo.application.service.CargoSettlementService;
import com.airlinemanager.cargo.application.service.ChangeCargoServiceService;
import com.airlinemanager.cargo.application.service.ChangeRateService;
import com.airlinemanager.cargo.application.service.GetCargoService;
import com.airlinemanager.cargo.application.service.HandleWalletAnswerService;
import com.airlinemanager.cargo.application.service.ReplicateFreightersService;
import com.airlinemanager.cargo.application.service.ReplicateRoutesService;
import com.airlinemanager.cargo.application.service.ReplicateUnlocksService;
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
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    @Bean
    ReplicateRoutesUseCase replicateRoutesUseCase(CargoMarketRepository markets, GameClockRepository clocks,
                                                  ProcessedEvents processedEvents) {
        return new ReplicateRoutesService(markets, clocks, processedEvents);
    }

    @Bean
    ReplicateFreightersUseCase replicateFreightersUseCase(FreighterSegments segments, GameClockRepository clocks,
                                                          ProcessedEvents processedEvents) {
        return new ReplicateFreightersService(segments, clocks, processedEvents);
    }

    @Bean
    ReplicateUnlocksUseCase replicateUnlocksUseCase(CargoUnlockRepository unlocks, CargoCursorRepository cursors,
                                                    GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new ReplicateUnlocksService(unlocks, cursors, clocks, processedEvents);
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(CargoDayRepository days, ProcessedEvents processedEvents) {
        return new HandleWalletAnswerService(days, processedEvents);
    }

    @Bean
    ChangeRateUseCase changeRateUseCase(CargoMarketRepository markets, FreighterSegments segments,
                                        CargoUnlockRepository unlocks, GameClockRepository clocks, Clock clock) {
        return new ChangeRateService(markets, segments, unlocks, clocks, clock);
    }

    @Bean
    ChangeCargoServiceUseCase changeCargoServiceUseCase(CargoServicesRepository services,
                                                        CargoUnlockRepository unlocks, GameClockRepository clocks,
                                                        DomainEventPublisher eventPublisher, Clock clock) {
        return new ChangeCargoServiceService(services, unlocks, clocks, eventPublisher, clock);
    }

    @Bean
    GetCargoQuery getCargoQuery(CargoMarketRepository markets, FreighterSegments segments,
                                CargoServicesRepository services, CargoUnlockRepository unlocks,
                                CargoDayRepository days, GameClockRepository clocks, Clock clock) {
        return new GetCargoService(markets, segments, services, unlocks, days, clocks, clock);
    }

    @Bean
    SettleCargoDaysUseCase settleCargoDaysUseCase(CargoCursorRepository cursors, CargoDayRepository days,
                                                  CargoMarketRepository markets, FreighterSegments segments,
                                                  CargoServicesRepository services,
                                                  DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                                  Clock clock) {
        return new CargoSettlementService(cursors, days, markets, segments, services, eventPublisher, clocks, clock);
    }
}
