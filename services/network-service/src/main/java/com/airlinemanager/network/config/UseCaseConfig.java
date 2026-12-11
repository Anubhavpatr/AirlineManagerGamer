package com.airlinemanager.network.config;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.BuyHubUseCase;
import com.airlinemanager.network.application.port.in.CloseRouteUseCase;
import com.airlinemanager.network.application.port.in.GetAuditsQuery;
import com.airlinemanager.network.application.port.in.GetHubsQuery;
import com.airlinemanager.network.application.port.in.GetRoutesQuery;
import com.airlinemanager.network.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.network.application.port.in.OpenRouteUseCase;
import com.airlinemanager.network.application.port.in.QuoteRouteQuery;
import com.airlinemanager.network.application.port.in.RequestAuditUseCase;
import com.airlinemanager.network.application.port.out.AirportCatalogue;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.ProcessedEvents;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.application.port.out.RouteRepository;
import com.airlinemanager.network.application.service.AuditRequester;
import com.airlinemanager.network.application.service.BuyHubService;
import com.airlinemanager.network.application.service.CloseRouteService;
import com.airlinemanager.network.application.service.GetAuditsService;
import com.airlinemanager.network.application.service.GetHubsService;
import com.airlinemanager.network.application.service.GetRoutesService;
import com.airlinemanager.network.application.service.HandleWalletAnswerService;
import com.airlinemanager.network.application.service.HubPurchaser;
import com.airlinemanager.network.application.service.OpenRouteService;
import com.airlinemanager.network.application.service.PaymentTimeoutService;
import com.airlinemanager.network.application.service.QuoteRouteService;
import com.airlinemanager.network.application.service.RequestAuditService;
import com.airlinemanager.network.application.service.RouteRequester;
import com.airlinemanager.network.domain.model.AuditPricing;
import com.airlinemanager.network.domain.model.DemandEstimator;
import com.airlinemanager.network.domain.model.DiscountCurve;
import com.airlinemanager.network.domain.model.HubPricing;
import com.airlinemanager.network.domain.model.PricingRule;
import com.airlinemanager.network.domain.model.RoutePricing;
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

    // --- game-design rules (fail startup on bad numbers) ------------------------------------------

    @Bean
    RoutePricing routePricing(NetworkProperties properties) {
        NetworkProperties.Discount d = properties.discount();
        return new RoutePricing(new PricingRule(properties.pricing().base(), properties.pricing().perKm()),
                new DiscountCurve(d.startPercent(), d.decay(), d.minPercent()), properties.minimumDistanceKm());
    }

    @Bean
    HubPricing hubPricing(NetworkProperties properties) {
        NetworkProperties.Hubs.HubPricing p = properties.hubs().pricing();
        return new HubPricing(p.base(), p.perPassenger(), p.perOwnedHub());
    }

    @Bean
    AuditPricing auditPricing(NetworkProperties properties) {
        return new AuditPricing(properties.audits().costPerStar());
    }

    @Bean
    DemandEstimator demandEstimator(NetworkProperties properties) {
        NetworkProperties.Demand d = properties.demand();
        return new DemandEstimator(d.weeklyFactor(), d.economyPercent(), d.businessPercent(), d.firstPercent());
    }

    // --- routes ------------------------------------------------------------------------------------

    @Bean
    RouteRequester routeRequester(RouteRepository routes, HubRepository hubs, DomainEventPublisher eventPublisher,
                                  RoutePricing pricing, Clock clock) {
        return new RouteRequester(routes, hubs, eventPublisher, pricing, clock);
    }

    @Bean
    OpenRouteUseCase openRouteUseCase(HubRepository hubs, AirportCatalogue airports, RouteRequester requester) {
        return new OpenRouteService(hubs, airports, requester);
    }

    @Bean
    QuoteRouteQuery quoteRouteQuery(HubRepository hubs, RouteRepository routes, AirportCatalogue airports,
                                    RoutePricing pricing) {
        return new QuoteRouteService(hubs, routes, airports, pricing);
    }

    @Bean
    CloseRouteUseCase closeRouteUseCase(RouteRepository routes, DomainEventPublisher eventPublisher, Clock clock) {
        return new CloseRouteService(routes, eventPublisher, clock);
    }

    @Bean
    GetRoutesQuery getRoutesQuery(RouteRepository routes) {
        return new GetRoutesService(routes);
    }

    // --- hubs --------------------------------------------------------------------------------------

    @Bean
    HubPurchaser hubPurchaser(HubRepository hubs, DomainEventPublisher eventPublisher, HubPricing pricing,
                              Clock clock) {
        return new HubPurchaser(hubs, eventPublisher, pricing, clock);
    }

    @Bean
    BuyHubUseCase buyHubUseCase(AirportCatalogue airports, HubPurchaser purchaser) {
        return new BuyHubService(airports, purchaser);
    }

    @Bean
    GetHubsQuery getHubsQuery(HubRepository hubs, RouteRepository routes, AirportCatalogue airports,
                              HubPricing pricing) {
        return new GetHubsService(hubs, routes, airports, pricing);
    }

    // --- audits ------------------------------------------------------------------------------------

    @Bean
    AuditRequester auditRequester(RouteAuditRepository audits, DomainEventPublisher eventPublisher,
                                  RoutePricing routePricing, AuditPricing auditPricing, Clock clock) {
        return new AuditRequester(audits, eventPublisher, routePricing, auditPricing, clock);
    }

    @Bean
    RequestAuditUseCase requestAuditUseCase(HubRepository hubs, AirportCatalogue airports, AuditRequester requester) {
        return new RequestAuditService(hubs, airports, requester);
    }

    @Bean
    GetAuditsQuery getAuditsQuery(RouteAuditRepository audits) {
        return new GetAuditsService(audits);
    }

    // --- wallet saga -------------------------------------------------------------------------------

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(RouteRepository routes, HubRepository hubs,
                                                        RouteAuditRepository audits, ProcessedEvents processedEvents,
                                                        DomainEventPublisher eventPublisher, RoutePricing routePricing,
                                                        DemandEstimator demandEstimator, Clock clock) {
        return new HandleWalletAnswerService(routes, hubs, audits, processedEvents, eventPublisher, routePricing,
                demandEstimator, clock);
    }

    /** Both {@code ListOverduePaymentsQuery} and {@code CancelOverduePaymentUseCase}. */
    @Bean
    PaymentTimeoutService paymentTimeoutService(RouteRepository routes, HubRepository hubs,
                                                RouteAuditRepository audits, DomainEventPublisher eventPublisher,
                                                Clock clock, NetworkProperties properties) {
        return new PaymentTimeoutService(routes, hubs, audits, eventPublisher, clock, properties.paymentTimeout());
    }
}
