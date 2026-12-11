package com.airlinemanager.world.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.world.application.port.in.GetAirportQuery;
import com.airlinemanager.world.application.port.in.GetGameClockQuery;
import com.airlinemanager.world.application.port.in.ListAirportsQuery;
import com.airlinemanager.world.application.port.in.ListContinentsQuery;
import com.airlinemanager.world.application.port.in.ListCountriesQuery;
import com.airlinemanager.world.application.port.in.ListCountryAirportsQuery;
import com.airlinemanager.world.application.port.in.StartGameWorldUseCase;
import com.airlinemanager.world.application.port.out.AirportRepository;
import com.airlinemanager.world.application.port.out.CountryRepository;
import com.airlinemanager.world.application.port.out.GameWorldRepository;
import com.airlinemanager.world.application.service.GetAirportService;
import com.airlinemanager.world.application.service.GetGameClockService;
import com.airlinemanager.world.application.service.ListAirportsService;
import com.airlinemanager.world.application.service.ListContinentsService;
import com.airlinemanager.world.application.service.ListCountriesService;
import com.airlinemanager.world.application.service.ListCountryAirportsService;
import com.airlinemanager.world.application.service.StartGameWorldService;
import com.airlinemanager.world.domain.model.AirportMarketRules;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(MarketProperties.class)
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
    AirportMarketRules airportMarketRules(MarketProperties properties) {
        return properties.toRules();
    }

    @Bean
    ListAirportsQuery listAirportsQuery(AirportRepository airports, AirportMarketRules rules) {
        return new ListAirportsService(airports, rules);
    }

    @Bean
    GetAirportQuery getAirportQuery(AirportRepository airports, AirportMarketRules rules) {
        return new GetAirportService(airports, rules);
    }

    @Bean
    ListContinentsQuery listContinentsQuery(CountryRepository countries, AirportRepository airports) {
        return new ListContinentsService(countries, airports);
    }

    @Bean
    ListCountriesQuery listCountriesQuery(CountryRepository countries, AirportRepository airports) {
        return new ListCountriesService(countries, airports);
    }

    @Bean
    ListCountryAirportsQuery listCountryAirportsQuery(CountryRepository countries, AirportRepository airports,
                                                      AirportMarketRules rules) {
        return new ListCountryAirportsService(countries, airports, rules);
    }
}
