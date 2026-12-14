package com.airlinemanager.staff.adapter.in.messaging;

import com.airlinemanager.outbox.EventEnvelope;
import com.airlinemanager.staff.application.port.in.AssetFact;
import com.airlinemanager.staff.domain.model.AssetKind;
import com.airlinemanager.staff.domain.model.PlayerId;

import static com.airlinemanager.staff.adapter.in.messaging.EnvelopeReader.required;

/** Shared parsing of the asset events' ids: missing or malformed ids can never succeed (DLT). */
final class Facts {

    private Facts() {
    }

    static PlayerId player(EventEnvelope envelope, String raw) {
        String value = required(raw, envelope.eventType() + ".playerId");
        try {
            return PlayerId.of(value);
        } catch (RuntimeException e) {
            throw new UnprocessableEventException(envelope.eventType() + " with a malformed playerId");
        }
    }

    static String assetId(EventEnvelope envelope, String raw, String field) {
        String value = required(raw, envelope.eventType() + "." + field).strip();
        if (value.isEmpty()) {
            throw new UnprocessableEventException(envelope.eventType() + " with a blank " + field);
        }
        return value;
    }

    static AssetFact asset(EventEnvelope envelope, String playerId, AssetKind kind, String assetId, String field,
                           int jobs) {
        return new AssetFact(envelope.eventId(), player(envelope, playerId), kind, assetId(envelope, assetId, field),
                jobs);
    }
}
