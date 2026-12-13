package com.airlinemanager.operations.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.operations.application.port.in.RequestSimulationUseCase;
import com.airlinemanager.operations.application.port.in.StudyView;
import com.airlinemanager.operations.application.port.out.GameClockRepository;
import com.airlinemanager.operations.application.port.out.MarketStudyRepository;
import com.airlinemanager.operations.application.port.out.RouteMarketRepository;
import com.airlinemanager.operations.application.port.out.StudyDiscountRepository;
import com.airlinemanager.operations.domain.exception.RouteMarketNotFoundException;
import com.airlinemanager.operations.domain.model.DemandModel;
import com.airlinemanager.operations.domain.model.Fares;
import com.airlinemanager.operations.domain.model.GameCalendar;
import com.airlinemanager.operations.domain.model.MarketStudy;
import com.airlinemanager.operations.domain.model.PlayerId;
import com.airlinemanager.operations.domain.model.RequestId;
import com.airlinemanager.operations.domain.model.RouteId;
import com.airlinemanager.operations.domain.model.RouteMarket;
import com.airlinemanager.operations.domain.model.StudyId;
import com.airlinemanager.operations.domain.model.StudyDiscount;
import com.airlinemanager.operations.domain.model.StudyDiscounts;
import com.airlinemanager.operations.domain.model.StudyPricing;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * A paid simulation: the new study and its {@code wallet.DebitRequested} outbox row. The market is
 * read without a lock: a simulation changes nothing, and the result is computed when the fee is paid. The fee
 * gets the player's simulation discount from operations' own {@code player_study_discount}, read in this
 * transaction (round 8, ADR 0028; no remote call).
 */
public class RequestSimulationService implements RequestSimulationUseCase {

    private final RouteMarketRepository markets;
    private final MarketStudyRepository studies;
    private final DomainEventPublisher eventPublisher;
    private final GameClockRepository clocks;
    private final StudyDiscountRepository discounts;
    private final DemandModel demand;
    private final StudyPricing pricing;
    private final Clock clock;

    public RequestSimulationService(RouteMarketRepository markets, MarketStudyRepository studies,
                                    DomainEventPublisher eventPublisher, GameClockRepository clocks,
                                    StudyDiscountRepository discounts, DemandModel demand, StudyPricing pricing,
                                    Clock clock) {
        this.markets = markets;
        this.studies = studies;
        this.eventPublisher = eventPublisher;
        this.clocks = clocks;
        this.discounts = discounts;
        this.demand = demand;
        this.pricing = pricing;
        this.clock = clock;
    }

    @Override
    @Transactional
    public StudyView requestSimulation(PlayerId playerId, RouteId routeId, Fares fares) {
        RouteMarket market = markets.findById(routeId)
                .filter(m -> m.isOwnedBy(playerId) && !m.isTombstone())
                .orElseThrow(() -> new RouteMarketNotFoundException(routeId));
        Instant now = clock.instant();
        StudyDiscount discount = discounts.find(playerId).map(StudyDiscounts::simulation).orElse(StudyDiscount.NONE);
        MarketStudy study = MarketStudy.requestSimulation(StudyId.newId(), market, fares, demand, pricing, discount,
                RequestId.newId(), now);
        studies.save(study);
        eventPublisher.publish(study.pullDomainEvents());
        return StudyView.of(study, GameCalendar.dayOf(clocks.current().gameTimeAt(now)));
    }
}
