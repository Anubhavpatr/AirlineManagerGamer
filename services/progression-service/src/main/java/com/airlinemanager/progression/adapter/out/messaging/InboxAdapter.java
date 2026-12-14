package com.airlinemanager.progression.adapter.out.messaging;

import com.airlinemanager.progression.application.port.out.ProcessedEvents;
import com.airlinemanager.outbox.ProcessedEventStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** {@link ProcessedEvents} backed by the shared inbox table, keyed by this service's consumer group. */
@Component
class InboxAdapter implements ProcessedEvents {

    private final ProcessedEventStore store;
    private final String consumer;

    InboxAdapter(ProcessedEventStore store, @Value("${spring.kafka.consumer.group-id}") String consumer) {
        this.store = store;
        this.consumer = consumer;
    }

    @Override
    public boolean markProcessed(UUID eventId) {
        return store.markProcessed(consumer, eventId);
    }
}
