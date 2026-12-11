package com.airlinemanager.network.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.application.service.CloseRouteService;
import com.airlinemanager.network.application.service.GetRoutesService;
import com.airlinemanager.network.application.service.HandleWalletAnswerService;
import com.airlinemanager.network.application.service.OpenRouteService;
import com.airlinemanager.network.application.service.PaymentTimeoutService;
import com.airlinemanager.network.application.service.RouteRequester;
import com.airlinemanager.network.domain.model.PricingRule;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Wires use cases to their ports. Application services carry no Spring stereotypes. */
@Configuration
@EnableConfigurationProperties(NetworkProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Fails startup if a pricing number is negative. */
    @Bean
    PricingRule pricingRule(NetworkProperties properties) {
        return new PricingRule(properties.pricing().base(), properties.pricing().perKm());
    }

    @Bean
    RouteRequester routeRequester(RouteRepository routes, DomainEventPublisher eventPublisher, PricingRule pricing,
                                  Clock clock) {
        return new RouteRequester(routes, eventPublisher, pricing, clock);
    }

    @Bean
    OpenRouteUseCase openRouteUseCase(AirportCatalogue airports, RouteRequester requester) {
        return new OpenRouteService(airports, requester);
    }

    @Bean
    CloseRouteUseCase closeRouteUseCase(RouteRepository routes, DomainEventPublisher eventPublisher, Clock clock) {
        return new CloseRouteService(routes, eventPublisher, clock);
    }

    @Bean
    GetRoutesQuery getRoutesQuery(RouteRepository routes) {
        return new GetRoutesService(routes);
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(RouteRepository routes, ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, Clock clock) {
        return new HandleWalletAnswerService(routes, processedEvents, eventPublisher, clock);
    }

    /** Both {@code ListOverduePaymentsQuery} and {@code CancelOverduePaymentUseCase}. */
    @Bean
    PaymentTimeoutService paymentTimeoutService(RouteRepository routes, DomainEventPublisher eventPublisher,
                                                Clock clock, NetworkProperties properties) {
        return new PaymentTimeoutService(routes, eventPublisher, clock, properties.paymentTimeout());
    }
}
