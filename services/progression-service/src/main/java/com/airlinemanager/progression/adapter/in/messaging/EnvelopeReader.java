package com.airlinemanager.progression.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.Set;

/** Parses and checks envelopes. Unknown versions and bad shapes are not retryable (DLT). */
@Component
class EnvelopeReader {

    private final ObjectMapper objectMapper;

    EnvelopeReader(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** @return the envelope, or null if its event type is not one of {@code handled} */
    EventEnvelope read(String value, Set<String> handled) throws JsonProcessingException {
        EventEnvelope envelope = objectMapper.readValue(value, EventEnvelope.class);
        if (!handled.contains(envelope.eventType())) {
            return null;
        }
        if (envelope.eventVersion() != 1) {
            throw new UnprocessableEventException("Unsupported " + envelope.eventType()
                    + " version " + envelope.eventVersion());
        }
        if (envelope.eventId() == null || envelope.occurredAt() == null || envelope.payload() == null) {
            throw new UnprocessableEventException("Envelope without eventId, occurredAt or payload");
        }
        return envelope;
    }

    <T> T payload(EventEnvelope envelope, Class<T> type) throws JsonProcessingException {
        return objectMapper.treeToValue(envelope.payload(), type);
    }

    static <T> T required(T value, String what) {
        if (value == null) {
            throw new UnprocessableEventException("Missing " + what);
        }
        return value;
    }
}
