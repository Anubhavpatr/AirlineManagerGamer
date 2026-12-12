package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.HubView;
import com.airlinemanager.network.application.port.out.HubRepository;
import com.airlinemanager.network.application.port.out.HubRouteStats;
import com.airlinemanager.network.domain.exception.HubAlreadyExistsException;
import com.airlinemanager.network.domain.model.AirportProfile;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.HubPricing;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * The transactional half of buying a hub: the player's hub lock, the one-hub-per-airport check, the
 * hubs-owned count (free first hub, price), the new hub and its outbox rows, in one transaction.
 */
public class HubPurchaser {

    private final HubRepository hubs;
    private final DomainEventPublisher eventPublisher;
    private final HubPricing pricing;
    private final Clock clock;

    public HubPurchaser(HubRepository hubs, DomainEventPublisher eventPublisher, HubPricing pricing, Clock clock) {
        this.hubs = hubs;
        this.eventPublisher = eventPublisher;
        this.pricing = pricing;
        this.clock = clock;
    }

    @Transactional
    public HubView purchase(PlayerId playerId, AirportProfile airport) {
        // Serialises this player's purchases: "free", the price and the airport check all depend on
        // the player's other hubs.
        hubs.lockPlayerHubs(playerId);
        if (hubs.existsOwned(playerId, airport.iata())) {
            throw new HubAlreadyExistsException(airport.iata());
        }
        int hubsOwned = hubs.countOwned(playerId);
        Instant now = clock.instant();
        Hub hub = pricing.isFree(hubsOwned)
                ? Hub.openFree(HubId.newId(), playerId, airport, now)
                : Hub.requestPurchase(HubId.newId(), playerId, airport,
                        pricing.priceFor(airport.market().annualPassengers(), hubsOwned), RequestId.newId(), now);
        hubs.save(hub);
        eventPublisher.publish(hub.pullDomainEvents());
        return HubView.of(hub, HubRouteStats.NONE);
    }
}
