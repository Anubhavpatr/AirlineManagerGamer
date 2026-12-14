package com.airlinemanager.fleet.config;

import com.airlinemanager.fleet.application.service.UnlockModelsService;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import com.airlinemanager.fleet.application.port.out.ModelUnlocks;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.fleet.application.port.in.CacheGameClockUseCase;
import com.airlinemanager.fleet.application.port.in.ConfigureCabinUseCase;
import com.airlinemanager.fleet.application.port.in.DeliverAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.GetFleetQuery;
import com.airlinemanager.fleet.application.port.in.GetModelsQuery;
import com.airlinemanager.fleet.application.port.in.GetSaleQuoteQuery;
import com.airlinemanager.fleet.application.port.in.HandleWalletAnswerUseCase;
import com.airlinemanager.fleet.application.port.in.OrderAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.ReplicateRoutesUseCase;
import com.airlinemanager.fleet.application.port.in.RequestCheckUseCase;
import com.airlinemanager.fleet.application.port.in.ScheduleAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.SellAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftFromClosedRouteUseCase;
import com.airlinemanager.fleet.application.port.in.UnassignAircraftUseCase;
import com.airlinemanager.fleet.application.port.in.FulfilOrdersUseCase;
import com.airlinemanager.fleet.application.port.out.AircraftModelCatalogue;
import com.airlinemanager.fleet.application.port.out.AircraftOrderRepository;
import com.airlinemanager.fleet.application.port.out.DiscountCaps;
import com.airlinemanager.fleet.application.port.out.AircraftRepository;
import com.airlinemanager.fleet.application.port.out.GameClockRepository;
import com.airlinemanager.fleet.application.port.out.ProcessedEvents;
import com.airlinemanager.fleet.application.port.out.RouteReplica;
import com.airlinemanager.fleet.application.port.out.RunwayCategories;
import com.airlinemanager.fleet.application.service.AircraftAssigner;
import com.airlinemanager.fleet.application.service.AircraftOrderService;
import com.airlinemanager.fleet.application.service.OrderFulfilmentService;
import com.airlinemanager.fleet.application.service.AssignAircraftService;
import com.airlinemanager.fleet.application.service.CacheGameClockService;
import com.airlinemanager.fleet.application.service.ClosedRouteUnassigner;
import com.airlinemanager.fleet.application.service.ConfigureCabinService;
import com.airlinemanager.fleet.application.service.DeliveryService;
import com.airlinemanager.fleet.application.service.GetFleetService;
import com.airlinemanager.fleet.application.service.GetModelsService;
import com.airlinemanager.fleet.application.service.GetSaleQuoteService;
import com.airlinemanager.fleet.application.service.HandleWalletAnswerService;
import com.airlinemanager.fleet.application.service.OrderAircraftService;
import com.airlinemanager.fleet.application.service.PaymentTimeoutService;
import com.airlinemanager.fleet.application.service.ReplicateRoutesService;
import com.airlinemanager.fleet.application.service.RequestCheckService;
import com.airlinemanager.fleet.application.service.RouteCategoryStore;
import com.airlinemanager.fleet.application.service.RouteResolver;
import com.airlinemanager.fleet.application.service.ScheduleAircraftService;
import com.airlinemanager.fleet.application.service.SellAircraftService;
import com.airlinemanager.fleet.application.service.UnassignAircraftFromClosedRouteService;
import com.airlinemanager.fleet.application.service.UnassignAircraftService;
import com.airlinemanager.fleet.application.service.WornOutService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.random.RandomGenerator;

/**
 * Wires use cases to their ports. Application services carry no Spring stereotypes. Helpers with
 * their own transaction ({@link RouteCategoryStore}, {@link AircraftAssigner}, {@link ClosedRouteUnassigner})
 * are beans of their own so the transaction proxy applies.
 */
@Configuration
@EnableConfigurationProperties(FleetProperties.class)
class UseCaseConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Registrations ({@code AM-XXXX}). */
    @Bean
    RandomGenerator registrationRandom() {
        return new SecureRandom();
    }

    @Bean
    RouteCategoryStore routeCategoryStore(RouteReplica replica) {
        return new RouteCategoryStore(replica);
    }

    @Bean
    RouteResolver routeResolver(RouteReplica replica, RunwayCategories runwayCategories, RouteCategoryStore store) {
        return new RouteResolver(replica, runwayCategories, store);
    }

    @Bean
    GetModelsQuery getModelsQuery(AircraftModelCatalogue catalogue, RouteResolver routes, ModelUnlocks unlocks) {
        return new GetModelsService(catalogue, routes, unlocks);
    }

    @Bean
    UnlockModelsUseCase unlockModelsUseCase(AircraftModelCatalogue catalogue, ModelUnlocks unlocks, DiscountCaps caps,
                                            ProcessedEvents processedEvents) {
        return new UnlockModelsService(catalogue, unlocks, caps, processedEvents);
    }

    /** {@code GetOrderQuoteQuery}, {@code PlaceAircraftOrderUseCase} and {@code GetAircraftOrderQuery} (ADR 0039). */
    @Bean
    AircraftOrderService aircraftOrderService(AircraftModelCatalogue catalogue, ModelUnlocks unlocks,
                                              DiscountCaps caps, AircraftOrderRepository orders,
                                              DomainEventPublisher publisher, Clock clock) {
        return new AircraftOrderService(catalogue, unlocks, caps, orders, publisher, clock);
    }

    /** The {@code fleet.order-fulfilment} job's work (ADR 0039). */
    @Bean
    FulfilOrdersUseCase fulfilOrdersUseCase(AircraftOrderRepository orders, AircraftRepository aircraft,
                                            AircraftModelCatalogue catalogue, DomainEventPublisher publisher,
                                            RandomGenerator registrationRandom, Clock clock,
                                            FleetProperties properties) {
        return new OrderFulfilmentService(orders, aircraft, catalogue, publisher, registrationRandom, clock,
                properties.delivery().toDeliveryTimes());
    }

    @Bean
    OrderAircraftUseCase orderAircraftUseCase(AircraftModelCatalogue catalogue, AircraftRepository aircraft,
                                              ModelUnlocks unlocks, DomainEventPublisher publisher,
                                              RandomGenerator registrationRandom, Clock clock) {
        return new OrderAircraftService(catalogue, aircraft, unlocks, publisher, registrationRandom, clock);
    }

    @Bean
    GetFleetQuery getFleetQuery(AircraftRepository aircraft, GameClockRepository clocks, Clock clock) {
        return new GetFleetService(aircraft, clocks, clock);
    }

    @Bean
    ConfigureCabinUseCase configureCabinUseCase(AircraftRepository aircraft, GameClockRepository clocks,
                                                DomainEventPublisher publisher, Clock clock) {
        return new ConfigureCabinService(aircraft, clocks, publisher, clock);
    }

    @Bean
    AircraftAssigner aircraftAssigner(AircraftRepository aircraft, RouteReplica replica, GameClockRepository clocks,
                                      DomainEventPublisher publisher, Clock clock) {
        return new AircraftAssigner(aircraft, replica, clocks, publisher, clock);
    }

    @Bean
    AssignAircraftService assignAircraftService(AircraftRepository aircraft, RouteResolver routes,
                                                AircraftAssigner assigner) {
        return new AssignAircraftService(aircraft, routes, assigner);
    }

    @Bean
    ScheduleAircraftUseCase scheduleAircraftUseCase(AircraftRepository aircraft, RouteResolver routes,
                                                    AircraftAssigner assigner) {
        return new ScheduleAircraftService(aircraft, routes, assigner);
    }

    @Bean
    UnassignAircraftUseCase unassignAircraftUseCase(AircraftRepository aircraft, GameClockRepository clocks,
                                                    DomainEventPublisher publisher, Clock clock) {
        return new UnassignAircraftService(aircraft, clocks, publisher, clock);
    }

    @Bean
    RequestCheckUseCase requestCheckUseCase(AircraftRepository aircraft, AircraftModelCatalogue catalogue,
                                            GameClockRepository clocks, DomainEventPublisher publisher, Clock clock) {
        return new RequestCheckService(aircraft, catalogue, clocks, publisher, clock);
    }

    @Bean
    HandleWalletAnswerUseCase handleWalletAnswerUseCase(AircraftRepository aircraft, AircraftOrderRepository orders,
                                                        ProcessedEvents processedEvents,
                                                        DomainEventPublisher publisher, Clock clock,
                                                        FleetProperties properties) {
        return new HandleWalletAnswerService(aircraft, orders, processedEvents, publisher, clock,
                properties.delivery().toDeliveryTimes());
    }

    /** The {@code fleet.delivery} job's work (ADR 0020). */
    @Bean
    DeliverAircraftUseCase deliverAircraftUseCase(AircraftRepository aircraft, DomainEventPublisher publisher,
                                                  Clock clock) {
        return new DeliveryService(aircraft, publisher, clock);
    }

    @Bean
    GetSaleQuoteQuery getSaleQuoteQuery(AircraftRepository aircraft, GameClockRepository clocks, Clock clock) {
        return new GetSaleQuoteService(aircraft, clocks, clock);
    }

    @Bean
    SellAircraftUseCase sellAircraftUseCase(AircraftRepository aircraft, GameClockRepository clocks,
                                            DomainEventPublisher publisher, Clock clock) {
        return new SellAircraftService(aircraft, clocks, publisher, clock);
    }

    @Bean
    ReplicateRoutesUseCase replicateRoutesUseCase(RouteReplica replica, ProcessedEvents processedEvents) {
        return new ReplicateRoutesService(replica, processedEvents);
    }

    @Bean
    ClosedRouteUnassigner closedRouteUnassigner(AircraftRepository aircraft, GameClockRepository clocks,
                                                DomainEventPublisher publisher, Clock clock) {
        return new ClosedRouteUnassigner(aircraft, clocks, publisher, clock);
    }

    @Bean
    UnassignAircraftFromClosedRouteUseCase unassignAircraftFromClosedRouteUseCase(AircraftRepository aircraft,
                                                                                  ClosedRouteUnassigner unassigner) {
        return new UnassignAircraftFromClosedRouteService(aircraft, unassigner);
    }

    @Bean
    CacheGameClockUseCase cacheGameClockUseCase(GameClockRepository clocks, ProcessedEvents processedEvents) {
        return new CacheGameClockService(clocks, processedEvents);
    }

    /** Both {@code ListOverduePaymentsQuery} and {@code ExpireOverduePaymentUseCase}. */
    @Bean
    PaymentTimeoutService paymentTimeoutService(AircraftRepository aircraft, AircraftOrderRepository orders,
                                                DomainEventPublisher publisher, Clock clock,
                                                FleetProperties properties) {
        return new PaymentTimeoutService(aircraft, orders, publisher, clock, properties.paymentTimeout());
    }

    /** Both {@code ListAssignedAircraftQuery} and {@code UnassignWornOutAircraftUseCase}. */
    @Bean
    WornOutService wornOutService(AircraftRepository aircraft, GameClockRepository clocks,
                                  DomainEventPublisher publisher, Clock clock) {
        return new WornOutService(aircraft, clocks, publisher, clock);
    }
}
