package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.outbox.EventEnvelope;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader.required;

/**
 * Aircraft unlocks from {@code research.research.events.v1} (round 8, ADR 0028): {@code ResearchCompleted} v1
 * {@code AIRCRAFT_UNLOCK} effects (ref = modelId). Other research events and other effect kinds are ignored;
 * {@code effects}, effect entries, {@code ref} and {@code value} may be absent or {@code null}. An event with
 * no aircraft unlock writes nothing (not even an inbox row). Errors go through the existing error handler
 * (5 attempts, then the DLT).
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1: only what fleet needs, everything nullable. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String completedAt, List<EffectV1> effects) {
    }

    /** One effect; {@code value} is not used here and read as raw JSON so any shape is accepted. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record EffectV1(String kind, String ref, JsonNode value) {
    }

    private final UnlockModelsUseCase unlockModels;
    private final EnvelopeReader reader;

    ResearchEventsListener(UnlockModelsUseCase unlockModels, EnvelopeReader reader) {
        this.unlockModels = unlockModels;
        this.reader = reader;
    }

    @KafkaListener(id = "fleet-research-events", idIsGroup = false, topics = ConsumedTopics.RESEARCH_EVENTS)
    void onResearchEvent(ConsumerRecord<String, String> record) throws JsonProcessingException {
        EventEnvelope envelope = reader.read(record.value(), HANDLED);
        if (envelope == null) {
            return;
        }
        ResearchCompletedV1 p = reader.payload(envelope, ResearchCompletedV1.class);
        List<String> refs = aircraftUnlockRefs(p);
        if (refs.isEmpty()) {
            log.debug("{} {} ({}) unlocks no aircraft", envelope.eventType(), envelope.eventId(), p.researchId());
            return;
        }
        var outcome = unlockModels.researchCompleted(new ResearchCompletedFact(envelope.eventId(),
                envelope.occurredAt(), PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId")),
                p.researchId(), refs));
        log.info("{} {} ({}) for player {}: {}", envelope.eventType(), envelope.eventId(), p.researchId(),
                p.playerId(), outcome);
    }

    static List<String> aircraftUnlockRefs(ResearchCompletedV1 p) {
        return p.effects() == null ? List.of() : p.effects().stream()
                .filter(Objects::nonNull)
                .filter(e -> ConsumedTopics.AIRCRAFT_UNLOCK.equals(e.kind()))
                .map(EffectV1::ref)
                .filter(ref -> ref != null && !ref.isBlank())
                .distinct()
                .toList();
    }
}
