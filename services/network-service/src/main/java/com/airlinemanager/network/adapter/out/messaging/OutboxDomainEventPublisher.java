package com.airlinemanager.network.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.network.domain.event.AuditPaymentRequested;
import com.airlinemanager.network.domain.event.AuditRefundRequested;
import com.airlinemanager.network.domain.event.HubOpened;
import com.airlinemanager.network.domain.event.HubPaymentRequested;
import com.airlinemanager.network.domain.event.HubPurchaseCancelled;
import com.airlinemanager.network.domain.event.HubRefundRequested;
import com.airlinemanager.network.domain.event.RouteClosed;
import com.airlinemanager.network.domain.event.RouteOpened;
import com.airlinemanager.network.domain.event.RouteOpeningCancelled;
import com.airlinemanager.network.domain.event.RouteOpeningRequested;
import com.airlinemanager.network.domain.event.RoutePaymentRequested;
import com.airlinemanager.network.domain.event.RouteRefundRequested;
import com.airlinemanager.network.domain.model.HubId;
import com.airlinemanager.network.domain.model.MarketSize;
import com.airlinemanager.network.domain.model.Money;
import com.airlinemanager.network.domain.model.PlayerId;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Maps domain events to outbox rows in the caller's transaction. Route events go to
 * {@code network.route.events.v1}, hub events to {@code network.hub.events.v1}; payment and refund
 * requests go to the Wallet context's command topic in its own published language. Audits publish
 * only wallet requests. Everything is keyed by player id, so one player's events and wallet requests
 * stay in order (ADR 0008, ADR 0015).
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String ROUTE_AGGREGATE = "Route";
    static final String HUB_AGGREGATE = "Hub";
    static final String WALLET_AGGREGATE = "Wallet";
    static final String ROUTE_OPENING_REQUESTED = "network.RouteOpeningRequested";
    static final String ROUTE_OPENED = "network.RouteOpened";
    static final String ROUTE_OPENING_CANCELLED = "network.RouteOpeningCancelled";
    static final String ROUTE_CLOSED = "network.RouteClosed";
    static final String HUB_OPENED = "network.HubOpened";
    static final String HUB_PURCHASE_CANCELLED = "network.HubPurchaseCancelled";
    static final String DEBIT_REQUESTED = "wallet.DebitRequested";
    static final String CREDIT_REQUESTED = "wallet.CreditRequested";
    static final String OPEN_REASON = "route.open";
    static final String REFUND_REASON = "route.refund";
    static final String HUB_PURCHASE_REASON = "hub.purchase";
    static final String HUB_REFUND_REASON = "hub.refund";
    static final String AUDIT_REASON = "route.audit";
    static final String AUDIT_REFUND_REASON = "audit.refund";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    static OutboxMessage toOutboxMessage(DomainEvent event) {
        return switch (event) {
            case RouteOpeningRequested e -> routeEvent(e, e.playerId(), ROUTE_OPENING_REQUESTED,
                    new RouteOpeningRequestedPayloadV1(e.routeId().toString(), e.playerId().toString(),
                            e.from().code(), e.to().code(), e.cost().amount(), e.requestId().toString(),
                            text(e.hubId()), e.grossCost().amount(), e.discountPercent()));
            case RouteOpened e -> routeEvent(e, e.playerId(), ROUTE_OPENED,
                    new RouteOpenedPayloadV1(e.routeId().toString(), e.playerId().toString(),
                            e.origin().iata().code(), e.destination().iata().code(),
                            e.origin().location().latitude(), e.origin().location().longitude(),
                            e.destination().location().latitude(), e.destination().location().longitude(),
                            e.distanceKm(), text(e.hubId()),
                            e.marketSizes().fromSize().map(MarketSize::value).orElse(null),
                            e.marketSizes().toSize().map(MarketSize::value).orElse(null)));
            case RouteOpeningCancelled e -> routeEvent(e, e.playerId(), ROUTE_OPENING_CANCELLED,
                    new RouteOpeningCancelledPayloadV1(e.routeId().toString(), e.playerId().toString(),
                            e.reason().code()));
            case RouteClosed e -> routeEvent(e, e.playerId(), ROUTE_CLOSED,
                    new RouteClosedPayloadV1(e.routeId().toString(), e.playerId().toString()));
            case RoutePaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(), OPEN_REASON));
            case RouteRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.refundRequestId().toString(), e.playerId(), e.amount(), REFUND_REASON));
            case HubOpened e -> hubEvent(e, e.playerId(), HUB_OPENED,
                    new HubOpenedPayloadV1(e.hubId().toString(), e.playerId().toString(), e.airport().iata().code(),
                            e.airport().location().latitude(), e.airport().location().longitude(),
                            e.runwayCategory(), e.free(), e.price().amount()));
            case HubPurchaseCancelled e -> hubEvent(e, e.playerId(), HUB_PURCHASE_CANCELLED,
                    new HubPurchaseCancelledPayloadV1(e.hubId().toString(), e.playerId().toString(),
                            e.iata().code(), e.reason().code()));
            case HubPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(), HUB_PURCHASE_REASON));
            case HubRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.refundRequestId().toString(), e.playerId(), e.amount(), HUB_REFUND_REASON));
            case AuditPaymentRequested e -> walletCommand(e, e.playerId(), DEBIT_REQUESTED,
                    moneyRequest(e.requestId().toString(), e.playerId(), e.amount(), AUDIT_REASON));
            case AuditRefundRequested e -> walletCommand(e, e.playerId(), CREDIT_REQUESTED,
                    moneyRequest(e.refundRequestId().toString(), e.playerId(), e.amount(), AUDIT_REFUND_REASON));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static String text(HubId hubId) {
        return hubId == null ? null : hubId.toString();
    }

    private static MoneyRequestPayloadV1 moneyRequest(String requestId, PlayerId playerId, Money amount,
                                                      String reason) {
        return new MoneyRequestPayloadV1(requestId, playerId.toString(), amount.currency().name(), amount.amount(),
                reason);
    }

    private static OutboxMessage routeEvent(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), ROUTE_AGGREGATE, playerId.toString(), eventType, 1,
                NetworkTopics.ROUTE_EVENTS, payload, event.occurredAt());
    }

    private static OutboxMessage hubEvent(DomainEvent event, PlayerId playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), HUB_AGGREGATE, playerId.toString(), eventType, 1,
                NetworkTopics.HUB_EVENTS, payload, event.occurredAt());
    }

    private static OutboxMessage walletCommand(DomainEvent event, PlayerId playerId, String eventType,
                                               Object payload) {
        return new OutboxMessage(event.eventId(), WALLET_AGGREGATE, playerId.toString(), eventType, 1,
                NetworkTopics.WALLET_COMMANDS, payload, event.occurredAt());
    }
}
