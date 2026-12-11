package com.airlinemanager.network.application.service;

import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.application.port.in.AuditView;
import com.airlinemanager.network.application.port.out.RouteAuditRepository;
import com.airlinemanager.network.domain.model.AirportMarket;
import com.airlinemanager.network.domain.model.AuditId;
import com.airlinemanager.network.domain.model.AuditPricing;
import com.airlinemanager.network.domain.model.Hub;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.network.domain.model.RequestId;
import com.airlinemanager.network.domain.model.RouteAudit;
import com.airlinemanager.network.domain.model.RoutePricing;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/**
 * The transactional half of requesting an audit: the new audit and its {@code wallet.DebitRequested}
 * outbox row. The hub is not locked: an active hub never leaves {@code ACTIVE}, and an audit changes
 * no price.
 */
public class AuditRequester {

    private final RouteAuditRepository audits;
    private final DomainEventPublisher eventPublisher;
    private final RoutePricing routePricing;
    private final AuditPricing auditPricing;
    private final Clock clock;

    public AuditRequester(RouteAuditRepository audits, DomainEventPublisher eventPublisher, RoutePricing routePricing,
                          AuditPricing auditPricing, Clock clock) {
        this.audits = audits;
        this.eventPublisher = eventPublisher;
        this.routePricing = routePricing;
        this.auditPricing = auditPricing;
        this.clock = clock;
    }

    @Transactional
    public AuditView request(PlayerId playerId, Hub hub, AirportMarket destination) {
        RouteAudit audit = RouteAudit.request(AuditId.newId(), playerId, hub.id(), hub.airport().market(), destination,
                routePricing, auditPricing, RequestId.newId(), clock.instant());
        audits.save(audit);
        eventPublisher.publish(audit.pullDomainEvents());
        return AuditView.of(audit);
    }
}
