package com.airlinemanager.wallet.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.wallet.domain.event.WalletCredited;
import com.airlinemanager.wallet.domain.event.WalletDebitRejected;
import com.airlinemanager.wallet.domain.event.WalletDebited;
import com.airlinemanager.wallet.domain.event.WalletOpened;
import com.airlinemanager.wallet.domain.model.Currency;
import com.airlinemanager.wallet.domain.model.Money;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Maps Wallet domain events to integration events in the outbox (caller's transaction). All go to
 * {@code wallet.wallet.events.v1}, keyed by player id, so one wallet's events stay in order.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AGGREGATE_TYPE = "Wallet";
    static final String WALLET_OPENED = "wallet.WalletOpened";
    static final String WALLET_CREDITED = "wallet.WalletCredited";
    static final String WALLET_DEBITED = "wallet.WalletDebited";
    static final String WALLET_DEBIT_REJECTED = "wallet.WalletDebitRejected";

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
            case WalletOpened e -> message(e, e.playerId().toString(), WALLET_OPENED,
                    new WalletOpenedPayloadV1(e.playerId().toString(), balances(e.balances())));
            case WalletCredited e -> message(e, e.playerId().toString(), WALLET_CREDITED,
                    new WalletCreditedPayloadV1(e.playerId().toString(), e.requestId().toString(),
                            e.amount().currency().name(), e.amount().amount(), e.reason().value(),
                            balances(e.balances())));
            case WalletDebited e -> message(e, e.playerId().toString(), WALLET_DEBITED,
                    new WalletDebitedPayloadV1(e.playerId().toString(), e.requestId().toString(),
                            e.amount().currency().name(), e.amount().amount(), e.reason().value(),
                            balances(e.balances())));
            case WalletDebitRejected e -> message(e, e.playerId().toString(), WALLET_DEBIT_REJECTED,
                    new WalletDebitRejectedPayloadV1(e.playerId().toString(), e.requestId().toString(),
                            e.amount().currency().name(), e.amount().amount(), e.reason().value(),
                            balances(e.balances()), e.rejectionCode()));
            default -> throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
        };
    }

    private static OutboxMessage message(DomainEvent event, String playerId, String eventType, Object payload) {
        return new OutboxMessage(event.eventId(), AGGREGATE_TYPE, playerId, eventType, 1,
                WalletTopics.WALLET_EVENTS, payload, event.occurredAt());
    }

    /** Currency name → whole units, in {@link Currency} order. */
    private static Map<String, Long> balances(Map<Currency, Money> balances) {
        Map<String, Long> result = new LinkedHashMap<>();
        balances.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(b -> result.put(b.getKey().name(), b.getValue().amount()));
        return result;
    }
}
