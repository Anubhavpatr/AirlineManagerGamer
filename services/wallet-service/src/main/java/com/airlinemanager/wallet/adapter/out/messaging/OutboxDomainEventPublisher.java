package com.airlinemanager.wallet.adapter.out.messaging;

import com.airlinemanager.domaincore.DomainEvent;
import com.airlinemanager.domaincore.DomainEventPublisher;
import com.airlinemanager.outbox.OutboxMessage;
import com.airlinemanager.outbox.OutboxWriter;
import com.airlinemanager.wallet.domain.event.WalletOpened;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Maps Wallet domain events to integration events in the outbox (caller's transaction).
 * {@code WalletCredited} / {@code WalletDebited} have no integration mapping yet: their payloads are
 * designed with the first use case that credits or debits (phase 5), so publishing one fails loudly.
 */
@Component
class OutboxDomainEventPublisher implements DomainEventPublisher {

    static final String AGGREGATE_TYPE = "Wallet";

    private final OutboxWriter outboxWriter;

    OutboxDomainEventPublisher(OutboxWriter outboxWriter) {
        this.outboxWriter = outboxWriter;
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        outboxWriter.write(events.stream().map(OutboxDomainEventPublisher::toOutboxMessage).toList());
    }

    private static OutboxMessage toOutboxMessage(DomainEvent event) {
        if (event instanceof WalletOpened e) {
            Map<String, Long> balances = new LinkedHashMap<>();
            e.balances().entrySet().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(b -> balances.put(b.getKey().name(), b.getValue().amount()));
            return new OutboxMessage(e.eventId(), AGGREGATE_TYPE, e.playerId().toString(),
                    "wallet.WalletOpened", 1, WalletTopics.WALLET_EVENTS,
                    new WalletOpenedPayloadV1(e.playerId().toString(), balances), e.occurredAt());
        }
        throw new IllegalArgumentException("No integration mapping for " + event.getClass().getName());
    }
}
