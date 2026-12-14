package com.airlinemanager.fleet.adapter.in.messaging;

import com.airlinemanager.fleet.application.port.in.ResearchCompletedFact;
import com.airlinemanager.fleet.application.port.in.UnlockModelsUseCase;
import com.airlinemanager.fleet.domain.model.PlayerId;
import com.airlinemanager.fleet.domain.model.PurchaseDiscountCap;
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
import java.util.OptionalInt;
import java.util.Set;

import static com.airlinemanager.fleet.adapter.in.messaging.EnvelopeReader.required;

/**
 * Aircraft unlocks from {@code research.research.events.v1} (round 8, ADR 0028): {@code ResearchCompleted} v1
 * {@code AIRCRAFT_UNLOCK} effects (ref = modelId), and since round 11 (ADR 0039) {@code PURCHASE_DISCOUNT_CAP_BP}
 * effects (no ref, {@code value} = the player's new total cap in basis points; the largest valid one of the
 * event counts, an absent, non-integral or out-of-range value is ignored). Other research events and other
 * effect kinds are ignored; {@code track} is not read; {@code effects}, effect entries, {@code ref} and
 * {@code value} may be absent or {@code null}. An event with neither writes nothing (not even an inbox row).
 * Errors go through the existing error handler (5 attempts, then the DLT).
 */
@Component
class ResearchEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ResearchEventsListener.class);
    private static final Set<String> HANDLED = Set.of(ConsumedTopics.RESEARCH_COMPLETED);

    /** Our reading of {@code research.ResearchCompleted} v1: only what fleet needs, everything nullable. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ResearchCompletedV1(String playerId, String researchId, String completedAt, List<EffectV1> effects) {
    }

    /** One effect; {@code value} is read as raw JSON so any shape is accepted (only integral caps are used). */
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
        OptionalInt cap = discountCapBp(p);
        if (refs.isEmpty() && cap.isEmpty()) {
            log.debug("{} {} ({}) unlocks no aircraft and sets no discount cap", envelope.eventType(),
                    envelope.eventId(), p.researchId());
            return;
        }
        var outcome = unlockModels.researchCompleted(new ResearchCompletedFact(envelope.eventId(),
                envelope.occurredAt(), PlayerId.of(required(p.playerId(), "ResearchCompleted.playerId")),
                p.researchId(), refs, cap.isPresent() ? cap.getAsInt() : null));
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

    /** The largest valid {@code PURCHASE_DISCOUNT_CAP_BP} value of the event (1..10,000 bp, integral), if any. */
    static OptionalInt discountCapBp(ResearchCompletedV1 p) {
        if (p.effects() == null) {
            return OptionalInt.empty();
        }
        List<EffectV1> caps = p.effects().stream()
                .filter(Objects::nonNull)
                .filter(e -> ConsumedTopics.PURCHASE_DISCOUNT_CAP_BP.equals(e.kind()))
                .toList();
        OptionalInt best = caps.stream()
                .map(EffectV1::value)
                .filter(v -> v != null && v.isIntegralNumber() && v.canConvertToLong())
                .mapToLong(JsonNode::longValue)
                .filter(PurchaseDiscountCap::isValidCap)
                .mapToInt(v -> (int) v)
                .max();
        if (best.isEmpty() && !caps.isEmpty()) {
            log.warn("ResearchCompleted ({}) carries {} without a valid value; ignored", p.researchId(),
                    ConsumedTopics.PURCHASE_DISCOUNT_CAP_BP);
        }
        return best;
    }
}
